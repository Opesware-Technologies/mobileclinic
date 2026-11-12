import React from 'react';
import '@testing-library/jest-dom/vitest';
import { vi } from 'vitest';

// JSDOM polyfills for responsive and modern browser APIs
if (typeof window !== 'undefined') {
  Object.defineProperty(window, 'matchMedia', {
    writable: true,
    value: (query: string) => ({
      matches: false,
      media: query,
      onchange: null,
      addListener: () => {},
      removeListener: () => {},
      addEventListener: () => {},
      removeEventListener: () => {},
      dispatchEvent: () => false,
    }),
  });

  if (!window.ResizeObserver) {
    window.ResizeObserver = class ResizeObserver {
      observe() {}
      unobserve() {}
      disconnect() {}
    };
  }

  if (!window.scrollTo) {
    window.scrollTo = () => {};
  }
}

// Mock Recharts ResponsiveContainer using createElement so .ts file parses cleanly
vi.mock('recharts', async (importOriginal) => {
  const original = await importOriginal<Record<string, any>>();
  return {
    ...original,
    ResponsiveContainer: ({ children }: { children?: React.ReactNode }) =>
      React.createElement('div', { style: { width: 600, height: 300 } }, children),
  };
});
