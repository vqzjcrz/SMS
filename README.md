# QuietSMS

A texting app for Android that blocks spam on its own, keeps group chats in one piece, and stays out of the way. Native Kotlin and Jetpack Compose, with no internet permission.

## Download

Get `QuietSMS-<version>.apk` from [Releases](../../releases) (tags `quietsms-N`). Every build is signed with the same key, so new versions install over old ones.

With [Obtainium](https://github.com/ImranR98/Obtainium): add this repository's URL and set **Filter APKs by regular expression** to `QuietSMS-.*\.apk`.

App ID: `com.vqzjcrz.quietsms`. Needs Android 10 or newer.

## First start

1. Open QuietSMS and tap **Set as default SMS app**. Android only lets the default app send and receive texts. You can switch back any time; your messages stay on the phone.
2. Allow **contacts** (names, and the "people you know always get through" rule), **phone** (reads your number from the SIM) and **notifications**.
3. If the inbox asks "Is +1 555… your number?", confirm it. If your SIM doesn't share its number, add it under **Settings → Your number**. QuietSMS uses it to keep group chats from splitting.
4. If the inbox says some chats were split by another app, tap **Fix permanently** (export a backup first if you like).

## Features

### Inbox

- **People** tab (default): **Pinned** chats first, then **Favorites**, then chats with your contacts and group chats, then everyone else, newest first. Long-press a chat (or use its ⋮ menu) to pin it or add it to favorites. In Pinned and Favorites, hold a chat and drag to reorder it; hold and let go without moving to open its menu.
- **Unread** tab: every unread chat, people and alerts together, newest first. Swipe any chat left or right to mark it read (or unread again).
- **Alerts** tab: short codes (like `72975`), named senders (like `CHASE`) and toll-free numbers. Unread counts on both tabs. A sender saved in your contacts always stays in People.
- **Copy code**: when an alert has a one-time code, its row shows **Copy 482913**. Notifications get the same button, which copies the code, marks the text read and clears the notification.
- Search across both tabs; long-press a chat to pin, mute, mark read or delete.

### Spam protection

One setting, three levels:

- **Off**: every text goes to your inbox.
- **Standard** (default): blocks toll, package, prize, fake-job, bank-phishing, loan and crypto scams, links from strangers, and texts sent from email addresses.
- **Strict**: only contacts, people you've texted and verification codes reach your inbox.

People in your contacts and anyone you've texted always get through. Two switches (**Allow verification codes**, **Block silently**) and three plain lists (**Blocked numbers**, **Blocked words**, **Always allow**) cover the rest. No patterns to write.

Blocked texts wait quietly in **Spam** (kept 7, 30 or 90 days, or forever). **Not spam** moves a text to your inbox and always allows that sender; blocked picture messages come back with their attachments. **Block number** is in each chat's menu.

### Group chats that stay together

Other apps often split one group into two threads: one for what you send and one for what you receive. That happens when your own number is left in the group's recipient list (common when the SIM doesn't report it), when one person is saved in different formats (`5551234567`, `+15551234567`), or after a backup import.

QuietSMS matches a conversation by **who's in it, minus you**, not by Android's thread number. Every spelling of a number is treated as the same person, and your number comes from the SIM, from you, or from your MMS history (the single "To" of a one-to-one MMS is always you). Split chats show up merged, and **Settings → Repair split group chats** fixes them in the system database so other apps see one thread too.

### Messaging

- SMS, MMS and group MMS. Photos, videos and files are shrunk to fit your carrier's MMS limit.
- Delivery reports (optional), long texts as one MMS (optional), retry for failed messages, manual MMS download.
- Notification reply and mark read, "respond via message" from the incoming-call screen, share text and media into a new chat.
- Its own MMS encoder and decoder, so it doesn't depend on the old android-smsmms library.

### Look

- Six themes: **Daylight**, **Midnight**, **OLED**, **Forest**, **Rose** and **Lavender**, or follow the system's dark mode (Daylight / Midnight).
- Inter typeface on a fixed type scale, 4-pt spacing grid and 48 dp touch targets.

### Backup

- **Import** an SMS Import/Export `.zip`, a Fossify Messages `.json` or a QuietSMS backup. Your number is learned from the backup first, every message goes through the same threading as above, and duplicates are skipped.
- **Export** a `.zip` in the SMS Import/Export format, attachments included.

## Privacy

QuietSMS has no internet permission. Spam checks run on the phone, and MMS goes through Android's own MMS service like any texting app. Nothing is sent anywhere else.

## Building

GitHub Actions (`.github/workflows/build.yml`) runs the unit tests and builds a release APK on every push to `main`, then publishes it as a release.

**Signing.** Builds are signed with the key in the repository secrets `KEYSTORE_BASE64` and `KEYSTORE_PASSWORD` (the key alias is detected; set `KEY_ALIAS` only if the keystore holds several keys). From Termux with `gh` logged in:

```bash
gh secret set KEYSTORE_BASE64 --repo vqzjcrz/SMS < <(base64 -w0 ~/path/to/your.keystore)
gh secret set KEYSTORE_PASSWORD --repo vqzjcrz/SMS
```

Without those secrets the build is left unsigned and comes with `sign-termux.sh`, which signs it on your phone with `apksigner` and opens the installer. Never commit a keystore; this repository is public.

**Locally:** JDK 17 and the Android SDK (platform 35), then `./gradlew testReleaseUnitTest assembleRelease`.

### Code layout

```
core/      number normalization, participant matching, code detection (unit tested)
spam/      spam engine (unit tested) + quarantine and restore
mms/pdu/   MMS PDU parser and composer (unit tested)
data/      telephony provider access, conversation index, settings
send/      SMS/MMS sending and callbacks
receive/   incoming SMS and MMS
notify/    notifications with reply, mark read and copy code
backup/    import, export, thread repair
ui/        Compose screens and themes
```

## License

QuietSMS is released under the [MIT License](LICENSE). Third-party parts keep their own licenses, listed in [licenses/THIRD_PARTY.md](licenses/THIRD_PARTY.md). The Inter typeface is under the SIL Open Font License ([licenses/Inter-OFL.txt](licenses/Inter-OFL.txt)).
