import type { FlowbaDesktopBridge } from "../main/preload";

declare global {
  interface Window {
    flowbaDesktop: FlowbaDesktopBridge;
  }
}

export {};
