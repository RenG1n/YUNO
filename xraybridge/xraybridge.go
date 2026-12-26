// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors
//
// Xray-core is a separate MPL-2.0 dependency. See LICENSES/XRAY-MPL-2.0.txt.
package xraybridge

import (
	"fmt"
	"os"
	"strconv"
	"sync"

	"github.com/xtls/xray-core/core"
	_ "github.com/xtls/xray-core/main/distro/all"
	_ "github.com/xtls/xray-core/proxy/tun"
)

var (
	mu sync.Mutex
	running *core.Instance
)

// Start launches Xray with a JSON configuration containing a TUN inbound.
// Android owns tunFD; Xray duplicates it and closes only its duplicate.
func Start(configJSON string, tunFD int32) error {
	mu.Lock()
	defer mu.Unlock()

	if running != nil && running.IsRunning() {
		return fmt.Errorf("Xray is already running")
	}
	if tunFD <= 0 {
		return fmt.Errorf("invalid Android TUN file descriptor")
	}
	if configJSON == "" {
		return fmt.Errorf("empty Xray configuration")
	}
	if err := os.Setenv("xray.tun.fd", strconv.FormatInt(int64(tunFD), 10)); err != nil {
		return err
	}

	instance, err := core.StartInstance("json", []byte(configJSON))
	if err != nil {
		_ = os.Unsetenv("xray.tun.fd")
		return err
	}
	running = instance
	return nil
}

// Stop closes the active Xray instance. It is safe to call more than once.
func Stop() error {
	mu.Lock()
	defer mu.Unlock()

	if running == nil {
		_ = os.Unsetenv("xray.tun.fd")
		return nil
	}
	err := running.Close()
	running = nil
	_ = os.Unsetenv("xray.tun.fd")
	return err
}

// Version returns the embedded Xray-core version.
func Version() string {
	return core.Version()
}
