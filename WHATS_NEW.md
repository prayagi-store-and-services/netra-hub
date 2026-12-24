## 1.5.12 - First-run setup: your profile, 3 emergency contacts, a test SMS

- Fresh installs now start with a 5-step setup instead of dropping straight into the dashboard: what the app does and does not promise, the SMS / location / notification permissions, your name and age, at least 3 emergency contacts (maximum 5), and a test SMS that has to reach each contact before setup counts as finished.
- The test message is clearly marked "TEST ONLY" and says that Android does not confirm delivery.
- Already using the app? If every required permission is already granted, setup does not block you - the app opens as before and a reminder card stays until the profile, 3 contacts and the test SMS are done. If a permission is still missing, setup shows instead.
- The readiness card states what is actually missing (profile, contacts, SMS permission, location, notifications) instead of showing "Ready" when it is not.

### Verification limits
- Automated CI evidence only (Android CI and the setup unit tests). Real SMS delivery, physical-phone setup and a real SOS are NOT VERIFIED on a device.

## 1.5.11 - Announcements no longer interrupt your media

- When a video, song or any other media is playing, spoken announcements are now skipped instead of cutting in. Your media is never paused, ducked or taken over by the app.
- Official disaster alerts (earthquakes and government emergency warnings) still speak even while media plays - deliberately, so a real warning is never missed.

## 1.5.10 - Reliability fixes

- If background monitoring cannot start (for example right after a restart), the app now says so and stops instead of claiming it is monitoring while nothing is running.
- A system stop or restart no longer silently switches off SOS: the setting you chose is kept.

## 1.5.9 - Safety and reliability audit fixes

- Official weather alerts survive outages: a SACHET/IMD feed failure, an unverified location or a check error no longer erases your last verified alert report. It stays until its own validity ends, and the app says "unavailable" instead of showing a false all-clear.
- Removed a 15-minute background worker that had no alert feed connected and always reported "no feed" - official alerts keep coming from the real NDMA SACHET + IMD checks, with fewer wakeups.
- The screen is no longer forced on. "Keep screen on" is now an opt-in switch in Settings (default off) to protect battery.
- Location sampling adapts: frequent fixes while driving, slower fixes while not - driving detection keeps working in both.
- The driving card now says plainly that the phone senses speed only and cannot tell whether you are driving or are a passenger.
- Thermal settings text corrected: the value is the battery's own temperature, not the phone's exact internal temperature.

## 1.5.8 - Timely update notices, cleaner settings

- Update checks now run at every app start and at most every 6 hours (was once a day), so a new version shows the in-app notice and notification the same day.
- Settings no longer shows the long static update explainer; the update line and Update button appear only when a newer version is verified. The beta/testing safety note stays.

## 1.5.7 - Tablet and smart-class layout

- On wide screens the app no longer stretches edge to edge: every tab stays centred in a comfortable reading column, and the app header is larger for distance viewing. Phone layouts are unchanged.

## 1.5.6 - GPS power saving (opt-in)

- New opt-in "GPS POWER SAVING" switch in Settings. While you are moving, location stays on; when the phone is still, location turns off and wakes for a few seconds every 5 minutes to refresh. Movement is read from the accelerometer; nothing is sent anywhere.
- Works while Hub safety monitoring is active. Android lets no app switch location by itself: this needs the one-time ADB grant of WRITE_SECURE_SETTINGS (the same step automation apps like MacroDroid use). Without the grant the switch explains the setup and nothing changes. Turning the feature off restores your previous location setting.

## 1.5.5 (Beta / testing) - IMD weather reports and warning repair

- Official IMD subdivision report selected on this phone using public area polygons. Current-date Green reports update silently; Yellow, Orange and Red warnings use notification and official-alert TTS on a colour change. No coordinates are sent to IMD.
- CAP reports of all standard severities can match the existing exact-area/validity checks. CAP severity is not guessed to be an IMD colour. Weather announcements use IMD colours once; separate non-weather Severe/Extreme official CAP safety alerts retain per-alert delivery.
- Last-check text no longer claims a complete IMD all-clear or successful delivery from a partial/already-seen feed batch. Reports name their source and scope.
- Checks remain about 30 minutes, subject to Android delays, not instant server push. Subdivision warnings are not every district nowcast or hourly forecast. No physical-phone acceptance claim; keep official IMD alerts enabled.

### Community links

- Settings has the five official Netra social profiles, Netra Hub website and a separate private complaint/feedback form.
- Links open only after a tap in an available external browser. No automatic follow, rating, post, new permission or background network call.
- Private feedback is sent through FormSubmit by the web form. No live form delivery or physical-phone test is claimed.

- Manual crash report wording now names third-party FormSubmit, HTTPS transport and lack of end-to-end encryption. Sending still requires preview and Send. The existing daily/monthly Firebase usage counter remains on by default and can be turned off in Settings.

## 1.5.4 (Beta / testing)
Safety and physical-device verification are incomplete; this is not a replacement for emergency services.
- Automatic newer-version popup and notification, with at most one metadata request per day. Android battery/network limits can delay checks; this is not instant release detection.
- Update opens this app's page in compatible Netra Ecosystem or the Eco website. Hub downloads or installs nothing.
- Removed manual update checking and the unused Install apps permission-panel entry. Install permission remains absent.

## 1.5.3
Newer-version notice and exact Hub update page in compatible Netra Ecosystem or the Eco website. No APK download or install in Hub. Existing legacy-updater retirement is unchanged.
