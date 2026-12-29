package main

import (
	"flag"
	"fmt"
	"math"
	"os"
	"os/signal"
	"syscall"

	"ir.pni/core/pnixray"
)

func main() {
	if len(os.Args) < 2 {
		fmt.Fprintln(os.Stderr, "usage: libxray.so <run|sni-spoof|version> [flags]")
		os.Exit(2)
	}

	switch os.Args[1] {
	case "version":
		fmt.Println(pnixray.GetXrayVersion())
		return

	case "run":
		fs := flag.NewFlagSet("run", flag.ExitOnError)
		cfgPath := fs.String("c", "", "path to xray json config")
		configLong := fs.String("config", "", "path to xray json config")
		_ = fs.Parse(os.Args[2:])
		path := *cfgPath
		if path == "" {
			path = *configLong
		}
		if path == "" {
			fmt.Fprintln(os.Stderr, "error: -c <config.json> is required")
			os.Exit(2)
		}
		if assetDir := os.Getenv("XRAY_LOCATION_ASSET"); assetDir != "" {
			pnixray.InitEnv(assetDir)
		}
		data, err := os.ReadFile(path)
		if err != nil {
			fmt.Fprintf(os.Stderr, "error reading config: %v\n", err)
			os.Exit(1)
		}
		if err := pnixray.StartXray(string(data)); err != nil {
			fmt.Fprintf(os.Stderr, "error starting xray: %v\n", err)
			os.Exit(1)
		}
		fmt.Println("pnixray: started")
		waitForSignal()
		_ = pnixray.StopXray()

	case "sni-spoof":
		fs := flag.NewFlagSet("sni-spoof", flag.ExitOnError)
		listen := fs.String("listen", "127.0.0.1:40443", "local listen address")
		target := fs.String("target", "", "remote host:port")
		fakeSni := fs.String("fake-sni", "www.cloudflare.com", "fake SNI")
		method := fs.String("method", "fragment", "spoof method")
		fragLen := fs.Int("frag-len", 12, "fragment length")
		fragDelay := fs.Int("frag-delay", 5, "fragment delay ms")
		_ = fs.Parse(os.Args[2:])
		if *target == "" {
			fmt.Fprintln(os.Stderr, "error: --target is required")
			os.Exit(2)
		}
		if *fragLen < 1 || *fragLen > math.MaxInt32 {
			fmt.Fprintf(os.Stderr, "error: --frag-len must be in 1..%d\n", math.MaxInt32)
			os.Exit(2)
		}
		if *fragDelay < 0 || *fragDelay > math.MaxInt32 {
			fmt.Fprintf(os.Stderr, "error: --frag-delay must be in 0..%d\n", math.MaxInt32)
			os.Exit(2)
		}
		if err := pnixray.StartSniSpoof(*listen, *target, *fakeSni, *method, int32(*fragLen), int32(*fragDelay)); err != nil {
			fmt.Fprintf(os.Stderr, "error starting sni-spoof: %v\n", err)
			os.Exit(1)
		}
		fmt.Printf("pnixray sni-spoof: %s -> %s (sni=%s)\n", *listen, *target, *fakeSni)
		waitForSignal()
		pnixray.StopSniSpoof()

	default:
		fmt.Fprintf(os.Stderr, "unknown command: %s\n", os.Args[1])
		os.Exit(2)
	}
}

func waitForSignal() {
	sigCh := make(chan os.Signal, 2)
	signal.Notify(sigCh, syscall.SIGINT, syscall.SIGTERM)
	<-sigCh
}
