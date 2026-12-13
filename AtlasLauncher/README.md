# Atlas 2.0 — navigation layer

Atlas is no longer a HOME launcher. Keep your original launcher and use Atlas's optional accessibility overlay handle. Start Atlas from the app drawer, enable its accessibility service using Android's supported settings flow, then customise the handle. The native navigation area remains available.

## Gestures
Single tap: voice. Double tap: translucent command centre. Hold: system assistant (not Circle to Search). Left: back. Right: recents. Up: home. Slow up: recents. Down: notifications. All mappings, size, visibility, accent, offset and haptics are configurable.

Voice uses Android SpeechRecognizer, prefers on-device recognition, and only enables system recognition fallback if explicitly opted in. It supports the listed navigation, media, app launch, web search, dialler, public settings, volume and brightness commands. It is not a general-purpose AI agent. No continuous microphone listener or screen-content collection.

The command centre offers installed-app search, quick controls, device-reported accessibility actions, public settings intents and a reviewed intent console. Android's actual privilege boundaries remain in force. Atlas cannot remove the system navigation bar globally, invoke Circle to Search directly, bypass enterprise policies, self-grant restricted settings or access private Android APIs. A zero-opacity handle remains touchable; keep the native gesture area clear and adjust the offset as needed.

## Build
From this directory: bash setup-codespace.sh && bash build.sh
Output: dist/Atlas-test.apk. Same package as Atlas 1.0; an in-place update requires the same signing key. The CI debug key may differ from a local Codespace debug key.

## Device checks
Verify the original launcher remains active; verify single/double/long press and each directional swipe from a normal app; test native system navigation, keyboard, screen lock, rotation, speech permissions and offline recognition; verify all supported system actions respect permission restrictions; disable the overlay in Atlas or Accessibility settings if needed.
