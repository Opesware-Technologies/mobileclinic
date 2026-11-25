/** Top-right header accessory of the main tab screens (the notification bell), provided by the tab layouts and rendered by Screen / Hero. */
import { createContext, useContext, type ReactNode } from 'react';

type Accessory = (onNavy: boolean) => ReactNode;
const Ctx = createContext<Accessory | null>(null);
export function HeaderAccessory({ render, children }: { render: Accessory; children: ReactNode }) {
  return <Ctx.Provider value={render}>{children}</Ctx.Provider>;
}
export const useHeaderAccessory = () => useContext(Ctx);
