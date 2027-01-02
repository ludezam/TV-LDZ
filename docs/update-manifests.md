# Update manifest

The final TV LDZ app (`br.com.ldz.tvldz`) reads the public `update.json` at the root of the `TV-LDZ` repository. Keep its `version`, `tag`, `apk`, `size`, `sha256`, and `package` values synchronized with each final-package GitHub release. Generate values with `tools/Write-UpdateManifest.ps1` and publish the updated manifest to the default branch.

The 2.3.1 transition build is historical and retains the legacy package `io.freemytv`. The current `br.com.ldz.tvldz` package updates in place and the 2.5.0 APK no longer includes the migration interface.

Signed builds are generated under `out/build.*/TV-LDZ.apk`. During private testing, write the candidate manifest to a path in `out/` with `-OutputPath`. The manifest writer uses `aapt` to verify the APK package and version and records its Android version code. Update the root manifest when the matching APK and tag are published.

The optional app cards use each app's own public update manifest and validate the downloaded APK before handing it to Android's installer.
