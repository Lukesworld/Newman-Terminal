# Atlas Launcher — initial source baseline
Android 10–15 launcher, using SDK 35 and Java 17. Contains a native app drawer, search, favorites, appearance controls, settings and web intent console, opt-in accessibility navigation overlay, and user-approved screen-lock administration. Existing Android device policies remain authoritative. No root, private API bypass, or automatic permission grants. Device owner status is displayed, not self-provisioned. This is not an unrestricted system shell or enterprise policy manager.

## Codespaces
Run `bash setup-codespace.sh` and accept the SDK licenses. Then `bash build.sh`. The resulting debug-signed test APK is `dist/Atlas-test.apk`, with a SHA-256 sidecar. CI uses the same build and uploads the signed test APK. Production distribution requires a private release signing key, device and accessibility testing, and a full release review.

The source was not Android-compiled in the authoring environment; the first build must be verified in Codespaces or CI. Test the Home role, app launch/search, favorites, orientation, Android 15 insets, permissions, overlay dismissal, and uninstall after removing administrator access. Android 10 and Android 15 should both be tested. The project is intentionally dependency-light, so APK size is not a reliable measure of functionality.
