/** Patient screen tests: rendered with react-native-web + react-dom in jsdom (jest-expo web preset), no extra test deps. Files are *.webtest.tsx under webtests/ so the default (native) jest run does not pick them up. Run: npx jest -c src/patient/jest.config.js */
const path = require('path');
const root = path.resolve(__dirname, '../..');
const base = require('jest-expo/web/jest-preset');
module.exports = {
  ...base,
  rootDir: root,
  setupFiles: [...(base.setupFiles ?? []), '<rootDir>/src/patient/webtests/setup.js'],
  roots: ['<rootDir>/src/patient'],
  testMatch: ['**/webtests/**/*.webtest.tsx'],
  transformIgnorePatterns: ['node_modules/(?!((jest-)?react-native|@react-native(-community)?)|expo(nent)?|@expo(nent)?/.*|react-navigation|@react-navigation/.*|@tanstack/.*|toqr)'],
};
