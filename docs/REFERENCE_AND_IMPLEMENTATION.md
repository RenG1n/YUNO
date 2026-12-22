# Reference-based implementation

YUNO is implemented independently. Reference applications are used to understand user-facing behavior and interaction patterns, not as a source of copied code, compiled classes, resources, or bundled binaries.

## What we inspect

- Information architecture: destinations, navigation hierarchy, and screen transitions.
- Interaction behavior: search entry, feed filters, player controls, settings, and account states.
- Visual language: spacing, typography, component hierarchy, motion, and accessibility.
- Runtime behavior: loading, empty, offline, permission, and error states.

## How we implement

1. Record the observable behavior and the user problem it solves.
2. Design a YUNO-native interaction and visual system.
3. Implement it with original Kotlin and Jetpack Compose components.
4. Add tests for state transitions and error handling where practical.
5. Compare the result against the intended behavior and improve usability and performance.

## Integrity rules

- Do not copy source code, DEX contents, proprietary resources, or compiled libraries from reference APKs.
- Do not present placeholder content as real YouTube results.
- Keep third-party dependencies and their licenses documented separately.
- Verify that every data source, authentication flow, and protocol is technically supported before promising compatibility.

## Current implementation boundary

The current project includes public-content search, direct video and playlist links, Android Share-sheet intake for YouTube URLs, paginated playlist contents, Media3 playback with a foreground MediaSessionService, background playback, resume points and Picture-in-Picture, on-demand YouTube comments, related-video queue and optional auto-play-next, local playback history, local saved videos, local subscriptions, channel pages, category-based discovery and a Shorts feed classified by NewPipe's short-form metadata. Subscription chronology and search history are stored locally. These are independent client-side implementations, not replacements for YouTube's private APIs or recommendation algorithms.

The Android VPN service uses an Xray Go bridge and supports per-app routing for explicitly selected external apps. The user interface deliberately blocks YUNO-only routing until a local proxy design is added. Proxy import covers the public URI and Xray JSON formats implemented by the parser; Happ encrypted subscription containers remain unsupported. Starting the engine is not treated as proof of end-to-end Internet connectivity.

Google account integration, cloud subscription synchronization, reliable end-to-end VPN diagnostics, release signing and physical-device QA remain incomplete. Each must be verified independently before it is described as production-ready.
