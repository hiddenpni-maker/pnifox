package main

import (
	"bytes"
	"encoding/binary"
	"fmt"
	"io"
	"sync"
)

const (
	tunSafeHeaderSize = 2
	tunSafeNormalType = uint8(0b00)
	tunSafeDataType   = uint8(0b10)

	wgDataPrefix     = 4
	wgDataHeaderSize = 16
	wgDataPrefixSize = 8
)

type tunSafeState struct {
	sendPrefix    []byte
	sendCount     uint64
	recvPrefix    []byte
	recvCount     uint64
	hasRecvPrefix bool
}

func newTunSafeState() *tunSafeState {
	return &tunSafeState{
		sendPrefix: make([]byte, wgDataPrefixSize),
		recvPrefix: make([]byte, wgDataPrefixSize),
	}
}

func (ts *tunSafeState) wgToTunSafe(wgPacket []byte) []byte {
	// Guard <= wgDataHeaderSize so 16-byte WG header packets never emit 0-length TunSafe data frames.
	if len(wgPacket) <= wgDataHeaderSize {
		return ts.wgToTunSafeNormal(wgPacket)
	}
	wgPrefix := wgPacket[:wgDataPrefixSize]
	var wgCount uint64
	_ = binary.Read(bytes.NewReader(wgPacket[wgDataPrefixSize:wgDataHeaderSize]), binary.LittleEndian, &wgCount)

	if bytes.Equal(wgPrefix, ts.sendPrefix) && wgCount == ts.sendCount+1 {
		ts.sendCount++
		return ts.wgToTunSafeData(wgPacket)
	}
	if wgPacket[0] == wgDataPrefix {
		copy(ts.sendPrefix, wgPrefix)
		ts.sendCount = wgCount
	}
	return ts.wgToTunSafeNormal(wgPacket)
}

func (ts *tunSafeState) wgToTunSafeNormal(wgPacket []byte) []byte {
	n := len(wgPacket)
	res := make([]byte, n+tunSafeHeaderSize)
	res[0] = uint8(n >> 8)
	res[1] = uint8(n & 0xFF)
	copy(res[tunSafeHeaderSize:], wgPacket)
	return res
}

func (ts *tunSafeState) wgToTunSafeData(wgPacket []byte) []byte {
	n := len(wgPacket) - wgDataHeaderSize
	res := make([]byte, n+tunSafeHeaderSize)
	res[0] = uint8(tunSafeDataType<<6 | uint8(n>>8))
	res[1] = uint8(n & 0xFF)
	copy(res[tunSafeHeaderSize:], wgPacket[wgDataHeaderSize:])
	return res
}

func (ts *tunSafeState) onRecvPacket(t byte, wgPacket []byte) {
	if t == tunSafeNormalType {
		if len(wgPacket) >= wgDataHeaderSize && wgPacket[0] == wgDataPrefix {
			copy(ts.recvPrefix, wgPacket[:wgDataPrefixSize])
			_ = binary.Read(bytes.NewReader(wgPacket[wgDataPrefixSize:wgDataHeaderSize]), binary.LittleEndian, &ts.recvCount)
			ts.recvCount++
			ts.hasRecvPrefix = true
		}
		return
	}
	if t == tunSafeDataType {
		ts.recvCount++
	}
}

func (ts *tunSafeState) prepareWgPacket(t byte, payloadSize int) ([]byte, int, error) {
	switch t {
	case tunSafeNormalType:
		return make([]byte, payloadSize), 0, nil
	case tunSafeDataType:
		if !ts.hasRecvPrefix {
			return nil, 0, fmt.Errorf("unexpected TunSafe data frame before normal prefix initialization")
		}
		offset := wgDataHeaderSize
		pkt := make([]byte, payloadSize+offset)
		copy(pkt[:wgDataPrefixSize], ts.recvPrefix)
		binary.LittleEndian.PutUint64(pkt[wgDataPrefixSize:wgDataHeaderSize], ts.recvCount)
		return pkt, offset, nil
	default:
		return nil, 0, fmt.Errorf("unknown TunSafe type: %d", t)
	}
}

type FrameWriter struct {
	mu            sync.Mutex
	w             io.Writer
	tunsafe       *tunSafeState
	lastFrameType byte
}

func NewFrameWriter(w io.Writer) *FrameWriter {
	return &FrameWriter{w: w, tunsafe: newTunSafeState()}
}

func (fw *FrameWriter) WritePacket(pkt []byte) error {
	_, err := fw.WritePacketWithMeta(pkt)
	return err
}

func (fw *FrameWriter) WritePacketWithMeta(pkt []byte) (byte, error) {
	fw.mu.Lock()
	defer fw.mu.Unlock()
	if len(pkt) == 0 || len(pkt) > 0x3FFF {
		return 0, fmt.Errorf("proton framing: invalid packet length %d (must be 1..16383)", len(pkt))
	}
	prevPrefix := make([]byte, len(fw.tunsafe.sendPrefix))
	copy(prevPrefix, fw.tunsafe.sendPrefix)
	prevCount := fw.tunsafe.sendCount
	framed := fw.tunsafe.wgToTunSafe(pkt)
	var ft byte
	if len(framed) > 0 {
		ft = framed[0] >> 6
	}
	if _, err := fw.w.Write(framed); err != nil {
		// Roll back TunSafe send state so a failed write never desyncs header compression.
		copy(fw.tunsafe.sendPrefix, prevPrefix)
		fw.tunsafe.sendCount = prevCount
		return ft, err
	}
	fw.lastFrameType = ft
	return ft, nil
}

type FrameReader struct {
	mu            sync.Mutex
	r             io.Reader
	tunsafe       *tunSafeState
	lastFrameType byte
}

func NewFrameReader(r io.Reader) *FrameReader {
	return &FrameReader{r: r, tunsafe: newTunSafeState()}
}

func (fr *FrameReader) ReadPacket(buf []byte) (int, error) {
	n, _, err := fr.ReadPacketWithMeta(buf)
	return n, err
}

func (fr *FrameReader) ReadPacketWithMeta(buf []byte) (int, byte, error) {
	fr.mu.Lock()
	defer fr.mu.Unlock()
	var hdr [tunSafeHeaderSize]byte
	if _, err := io.ReadFull(fr.r, hdr[:]); err != nil {
		return 0, 0, err
	}
	t := hdr[0] >> 6
	size := (int(hdr[0])&0x3F)<<8 | int(hdr[1])
	if size == 0 {
		return 0, t, fmt.Errorf("zero-length TunSafe frame")
	}
	wgPacket, offset, err := fr.tunsafe.prepareWgPacket(t, size)
	if err != nil {
		return 0, t, err
	}
	if _, err := io.ReadFull(fr.r, wgPacket[offset:]); err != nil {
		return 0, t, err
	}
	if len(wgPacket) > len(buf) {
		return 0, t, fmt.Errorf("buffer too small: %d > %d", len(wgPacket), len(buf))
	}
	copy(buf, wgPacket)
	fr.tunsafe.onRecvPacket(t, wgPacket)
	fr.lastFrameType = t
	return len(wgPacket), t, nil
}

func inspectWgHeader(pkt []byte) (wgType byte, ridx uint32, ctr uint64) {
	if len(pkt) == 0 {
		return 0, 0, 0
	}
	wgType = pkt[0]
	if len(pkt) >= wgDataHeaderSize && wgType == wgDataPrefix {
		ridx = binary.LittleEndian.Uint32(pkt[4:8])
		ctr = binary.LittleEndian.Uint64(pkt[8:16])
	}
	return wgType, ridx, ctr
}