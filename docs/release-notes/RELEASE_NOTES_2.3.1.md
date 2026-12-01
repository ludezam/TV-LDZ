# TV LDZ 2.3.1

- Separates the final app identity (`br.com.ldz.tvldz`) from the legacy package (`io.freemytv`).
- Provides a transition APK, signed with the legacy key, to export settings before installing the final app.
- Updates the public updater manifest to deliver `TV-LDZ.apk` for the final package.
- Includes both source variants and documents clean installation and migration.
