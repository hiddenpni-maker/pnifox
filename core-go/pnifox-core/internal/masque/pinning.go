package masque

import (
	"bytes"
	"crypto/x509"
	"encoding/base64"
	"encoding/pem"
	"errors"
	"strings"
)

// makePeerPubKeyVerifierStrict returns a TLS VerifyPeerCertificate callback that pins
// Cloudflare's enrolled MASQUE edge SubjectPublicKeyInfo (SPKI DER) public key.
// Fails closed if peerPubKey is empty or fails to decode, preventing accidental MITM.
func makePeerPubKeyVerifierStrict(peerPubKey string) (func(rawCerts [][]byte, verifiedChains [][]*x509.Certificate) error, error) {
	if strings.TrimSpace(peerPubKey) == "" {
		return nil, errors.New("masque: missing enrolled peer public key pin (re-enroll identity)")
	}
	expectedSPKI := decodePeerSPKI(peerPubKey)
	if len(expectedSPKI) == 0 {
		return nil, errors.New("masque: invalid enrolled peer public key pin (failed to decode SPKI)")
	}
	return func(rawCerts [][]byte, _ [][]*x509.Certificate) error {
		if len(rawCerts) == 0 {
			return errors.New("masque: server presented no TLS certificate")
		}
		cert, err := x509.ParseCertificate(rawCerts[0])
		if err != nil {
			return errors.New("masque: failed to parse peer TLS certificate")
		}
		if !bytes.Equal(cert.RawSubjectPublicKeyInfo, expectedSPKI) {
			return errors.New("masque: peer public key pin mismatch (possible MITM)")
		}
		return nil
	}, nil
}

// makePeerPubKeyVerifier keeps backward compatibility for callers expecting a verifier callback.
func makePeerPubKeyVerifier(peerPubKey string) func(rawCerts [][]byte, verifiedChains [][]*x509.Certificate) error {
	fn, err := makePeerPubKeyVerifierStrict(peerPubKey)
	if err != nil {
		return func([][]byte, [][]*x509.Certificate) error {
			return err
		}
	}
	return fn
}

func decodePeerSPKI(raw string) []byte {
	s := strings.TrimSpace(raw)
	if s == "" {
		return nil
	}
	if strings.Contains(s, "BEGIN PUBLIC KEY") {
		if blk, _ := pem.Decode([]byte(s)); blk != nil {
			return blk.Bytes
		}
		return nil
	}
	b, err := base64.StdEncoding.DecodeString(s)
	if err != nil {
		return nil
	}
	return b
}
