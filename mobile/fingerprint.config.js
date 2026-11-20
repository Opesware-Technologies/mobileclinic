/**
 * Runtime version = fingerprint of the native project (app.config.ts `runtimeVersion: { policy: 'fingerprint' }`).
 * Same skips as the default "balanced" preset, plus `extra`: it only carries JS-side values (API URL, release notes for the update banner),
 * so editing it must not create a new runtime (which would strand OTA updates). Versions are skipped too, so a patch bump stays OTA-compatible.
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
