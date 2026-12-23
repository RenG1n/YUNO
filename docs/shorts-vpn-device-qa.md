# YUNO Shorts + VPN device QA

This checklist is for physical-device verification. CI compilation and unit tests do not prove that YouTube playback or a configured VPN server works on a phone.

## YUNO-only route

- Import a valid Xray profile and select **YUNO only** routing.
- Start the local proxy and wait for the service to report that Xray is running.
- Run the route diagnostic. Confirm that SOCKS5 CONNECT and certificate-validated TLS to `www.youtube.com:443` succeeds.
- Open Search and load video metadata while the route is active.
- Open a normal video and confirm that it starts and continues playing.
- Open Shorts and confirm that resolving a stream and playback both work through the same route.
- Swipe to the next clip. Confirm the previous clip is paused and cannot continue playing audio.
- Pause, resume, mute, unmute, open the normal watch screen, and return to Shorts.
- While a clip is playing, change the route state (disconnect/reconnect Xray). Confirm playback recovers or displays a clear retryable error.
- Switch between Wi-Fi and mobile data. Confirm Xray reconnects and the app does not silently fall back to a direct route after a local-proxy failure.

## Separate VPN/TUN checks

- Test selected-app routing with a second installed app in the allow-list.
- Confirm that apps outside the allow-list keep their normal network route.
- Check DNS and IPv4/IPv6 behavior on the device.
- Test Android's VPN permission flow, service stop, process recreation and device restart.

## Results to record

- Device model and Android version.
- Xray profile protocol (never publish credentials, UUIDs, keys or subscription URLs).
- Whether the SOCKS5/TLS route diagnostic passed.
- Whether search, stream resolution, normal playback and Shorts playback passed.
- Whether Wi-Fi/mobile handover passed.
- Any exact error text and the action immediately before it.

Do not mark VPN production-ready based only on the Xray process reporting that it is running.
