const { defineConfig } = require('eslint/config');
const expoConfig = require('eslint-config-expo/flat');

module.exports = defineConfig([expoConfig, {
  files: ['**/*.config.js', 'scripts/**/*.mjs', 'src/patient/webtests/setup.js'],
  languageOptions: { globals: { __dirname: 'readonly', require: 'readonly', module: 'writable', process: 'readonly', console: 'readonly' } },
}, { ignores: ['dist/*', 'dist-audit/*', 'node_modules/*', '.expo/*'] }]);
