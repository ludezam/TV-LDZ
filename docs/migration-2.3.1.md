# Migrating to TV LDZ 2.3.1

These instructions describe the historical 2.3.1 transition. TV LDZ 2.5.0 updates the final package in place and does not include ZIP import or export.

TV LDZ 2.3.1 is available in two APKs because Android does not allow an installed app to change its package identifier during an update.

- **`TV-LDZ-2.3.1-Transicao.apk`** uses the legacy package `io.freemytv` and legacy signing certificate. Install it over an older TV LDZ installation to export the app's settings and compatible photo data to a ZIP.
- **`TV-LDZ.apk`** uses the final package `br.com.ldz.tvldz` and the TV LDZ signing certificate. Install it after exporting; open it and import the ZIP.

The two apps can coexist during migration. Verify the new app has the expected settings before removing the old one. Do not clear the old app's storage before exporting.

For a clean installation, install only `TV-LDZ.apk`. The public `update.json` and in-app updater target this final package. The transition app is a one-time bridge and is not updated by that manifest.
