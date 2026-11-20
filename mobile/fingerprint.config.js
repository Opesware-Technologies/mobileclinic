/**
 * Runtime version = fingerprint of the native project (app.config.ts `runtimeVersion: { policy: 'fingerprint' }`).
 * Same skips as the default "balanced" preset, plus `extra`: it only carries JS-side values (API URL, release notes for the update banner),
 * so editing it must not create a new runtime (which would strand OTA updates). Versions are skipped too, so a patch bump stays OTA-compatible.
 *
 * RISK of skipping ExpoConfigExtraSection / EasJson: anything placed in `extra` (or eas.json) does NOT change the runtime version.
 * Never move native plugin configuration (config plugin options, permissions, keys read at build time by native code) into `extra`
 * or eas.json: the native build would differ while the fingerprint stays the same, so an OTA update could load on a build that
 * does not match it. Native config belongs in `plugins`, `ios`, `android` or other fingerprinted sections only.
 */
/** @type {import('@expo/fingerprint').Config} */
module.exports = {
  sourceSkips: [
    'PackageJsonAndroidAndIosScriptsIfNotContainRun',
    'ExpoConfigVersions',
    'ExpoConfigRuntimeVersionIfString',
    'EasJson',
    'Easignore',
    'AutolinkingConfigPaths',
    'ExpoConfigExtraSection',
  ],
};
