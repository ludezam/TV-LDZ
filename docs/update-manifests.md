# Update manifest

The final TV LDZ app (`br.com.ldz.tvldz`) reads the public `update.json` at the root of the `TV-LDZ` repository. Keep its `version`, `tag`, `apk`, `size`, `sha256`, and `package` values synchronized with each final-package GitHub release. Generate values with `tools/Write-UpdateManifest.ps1` and publish the updated manifest to the default branch.

The 2.3.1 transition APK retains the legacy package `io.freemytv` and certificate solely for data export during migration. It does not use the final package's updater manifest; Android cannot update it into a different package. Users migrate by exporting settings from the transition app, installing the final APK, then importing the exported ZIP.

The optional app cards use each app's own public update manifest and validate the downloaded APK before handing it to Android's installer.
