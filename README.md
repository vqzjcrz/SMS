# QuietSMS

An SMS/MMS app for Android with spam blocking built in, group chats that don't split, and six themes.

Kotlin + Jetpack Compose · Android 10+ · no INTERNET permission

## Features

- **Texting:** SMS, MMS and group MMS. Photos, video and files are shrunk automatically to fit your carrier's limit. Also: delivery reports, reply from the notification, "respond via message" from the call screen, and share-to-app.
- **Spam protection** with one setting:
  - **Off:** everything goes to your inbox.
  - **Standard (default):** blocks toll, package, prize, fake-job, bank-phishing, loan and crypto scams, links from strangers, and email-to-text spam.
  - **Strict:** only contacts, people you've texted and verification codes get through.

  Contacts and anyone you've texted always get through. On top of the level you have two switches (allow verification codes, block silently) and three plain lists: blocked numbers, blocked words and always allow. Blocked texts wait in Spam. **Not spam** restores the text and allows the sender from then on.
- **Group chats that stay together:** conversations are matched by who's in them, minus your own number, so the same group never shows up as two threads. Your number comes from the SIM or is learned from your MMS history. Groups that are already split are shown merged, and *Settings → Repair split group chats* fixes them in the system database.
- **Themes:** Daylight, Midnight, OLED, Forest, Rose and Lavender, plus an option to follow the system's dark mode.
- **Backup:** imports SMS Import/Export `.zip` and Fossify Messages `.json` files (duplicates are skipped and groups are rebuilt correctly). Exports a `.zip` with attachments.

## Building

GitHub Actions (`.github/workflows/build.yml`) runs the unit tests and builds a release APK on every push to `main`. The APK is under **Actions → the run → Artifacts**.

For signed builds that update in place, add the repository secrets `QUIETSMS_KEYSTORE_B64`, `QUIETSMS_KEYSTORE_PASSWORD`, `QUIETSMS_KEY_ALIAS` and `QUIETSMS_KEY_PASSWORD`. Without them, each build is signed with a throwaway key. **Never commit the keystore; this repo is public.**

Local build: `./gradlew testReleaseUnitTest assembleRelease`

## Code layout

```
core/      number normalization + participant matching (unit tested)
spam/      SpamEngine (unit tested) + quarantine/restore
mms/pdu/   MMS PDU parser/composer (unit tested)
data/      telephony provider access, conversation index, settings
send/      SMS/MMS sending and callbacks
receive/   incoming SMS/MMS
notify/    notifications with reply / mark read
backup/    import, export, thread repair
ui/        Compose screens and themes
```

Manrope font © The Manrope Project Authors, SIL Open Font License (`FONT_LICENSE_OFL.txt`).
