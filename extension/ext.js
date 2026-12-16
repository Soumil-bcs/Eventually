// Runs before the app inside the extension popup: keeps the details in extension storage too,
// so the background check can rank new events and send alerts. Nothing leaves this browser.
window.EVENTUALLY_EXT = true;
window.EVENTUALLY_SITE = "https://eventually-7iq.pages.dev/";
document.body.classList.add("ext");
const api = typeof browser !== "undefined" ? browser : chrome;
window.EVENTUALLY_STORE = {
  get: k => { try { return JSON.parse(localStorage.getItem("ev:" + k)); } catch (_) { return null; } },
  set: (k, v) => {
    localStorage.setItem("ev:" + k, JSON.stringify(v));
    if (k === "profile" || k === "alerts") api.storage.local.set({ [k]: v });
  },
  clear: () => { Object.keys(localStorage).filter(k => k.startsWith("ev:")).forEach(k => localStorage.removeItem(k)); api.storage.local.clear(); },
};
// Opening the popup counts as seeing the new events.
api.action.setBadgeText({ text: "" });
api.storage.local.set({ unseen: 0 });
