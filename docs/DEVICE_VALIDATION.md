# YUNO device validation checklist

Automated CI verifies that the Android project compiles, JVM unit tests pass,
and a debug APK is produced. It cannot verify Android VPN routing, YouTube
stream extraction, notification behaviour, or media playback on a physical
device. Complete this checklist before calling the affected feature ready.

## VPN and imported profiles

- [ ] Import a valid VLESS link and confirm that it appears in the saved list.
- [ ] Import a standard HTTPS subscription and confirm that valid entries are
      imported while invalid entries produce a useful message.
- [ ] Import an ordinary Xray JSON outbound with advanced fields and confirm
      that the profile can be selected.
- [ ] Re-import an updated profile with the same stable ID and verify that the
      refreshed endpoint and credentials replace the old profile.
- [ ] Confirm that encrypted Happ subscriptions are clearly reported as
      unsupported, not silently treated as valid profiles.
- [ ] Grant Android VPN permission and connect only one explicitly selected
      third-party application.
- [ ] Verify that a non-selected application continues to use its normal route.
- [ ] Disconnect from the YUNO notification and from the app; verify both
      controls stop the tunnel and remove the VPN notification.
- [ ] Test Wi-Fi to cellular handover, cellular to Wi-Fi handover, temporary
      loss of all physical networks, and recovery after connectivity returns.
- [ ] Verify DNS and IPv4/IPv6 behaviour with independent leak tests while the
      selected app is using the tunnel. Do not infer leak resistance from the
      presence of TUN routes alone.
- [ ] In YUNO-only mode, run the route diagnostic and confirm a successful
      HTTP response from www.youtube.com through SOCKS5/Xray. A successful
      Xray start or TCP port probe alone is not proof of proxy authentication.
- [ ] Open a real YouTube video and several Shorts while YUNO-only is active;
      confirm playback and thumbnails load without direct-network fallback.
- [ ] Repeat the HTTP route diagnostic after Wi-Fi/mobile handover and after
      restoring connectivity from airplane mode.

## Playback and Android media controls

- [ ] Start a normal video and confirm audio/video remain synchronized.
- [ ] Lock the screen and confirm playback continues.
- [ ] Use the Android media notification to pause, resume, and seek.
- [ ] Switch to another app and return; confirm playback state is retained.
- [ ] Enter and exit Picture-in-Picture on supported Android versions.
- [ ] Stop playback and verify that the media notification disappears when
      the service is no longer needed.
- [ ] Test recovery after a network change and after the stream URL expires.

## YouTube extraction and navigation

- [ ] Search for a video, load another results page, and open a result.
- [ ] Open a channel page, subscribe locally, refresh its feed, and unsubscribe.
- [ ] Open a playlist and load more entries where continuation is available.
- [ ] Open a shared YouTube URL from another app.
- [ ] Open a shared supported VPN link and verify that it is routed to the
      import screen without exposing credentials in logs or notifications.
- [ ] Verify Shorts feed behaviour separately; it is a search-based feed and
      must not be described as the official personalized Shorts algorithm.

## Release gate

A feature is not device-verified until the relevant checks above have been
performed on at least one physical Android device and the device model,
Android version, and test result have been recorded in the release notes.
