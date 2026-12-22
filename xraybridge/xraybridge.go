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

// Start launches Xray with an Android-owned TUN file descriptor.
// Xray duplicates tunFD and closes only its duplicate.
func Start(configJSON string, tunFD int32) error {
	if tunFD <= 0 {
		return fmt.Errorf("invalid Android TUN file descriptor")
	}
	return start(configJSON, tunFD)
}

// StartLocalProxy launches a config that exposes only a loopback SOCKS inbound.
// No Android VPN permission or TUN descriptor is required for this mode.
func StartLocalProxy(configJSON string) error {
	return start(configJSON, 0)
}

func start(configJSON string, tunFD int32) error {
	mu.Lock()
	defer mu.Unlock()

	if running != nil && running.IsRunning() {
		return fmt.Errorf("Xray is already running")
	}
	if configJSON == "" {
		return fmt.Errorf("empty Xray configuration")
	}

	if tunFD > 0 {
		if err := os.Setenv("xray.tun.fd", strconv.FormatInt(int64(tunFD), 10)); err != nil {
			return err
		}
	} else {
		// Avoid inheriting a stale TUN descriptor when switching to local mode.
		_ = os.Unsetenv("xray.tun.fd")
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

// IsRunning reports the native Xray instance state without trusting
// Android service preferences, which may outlive a killed app process.
func IsRunning() bool {
	mu.Lock()
	defer mu.Unlock()
	return running != nil && running.IsRunning()
}

// Version returns the embedded Xray-core version.
func Version() string {
	return core.Version()
}
