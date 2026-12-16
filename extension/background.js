// Checks the public event feed every 30 minutes and shows a desktop alert for new events worth acting on.
if (typeof importScripts === "function" && !self.Match) importScripts("match.js");
const api = typeof browser !== "undefined" ? browser : chrome;
const FEED_URL = "https://raw.githubusercontent.com/Soumil-bcs/Eventually/feed/events.json";

api.runtime.onInstalled.addListener(async () => {
  api.alarms.create("check", { periodInMinutes: 30, delayInMinutes: 1 });
  const { since } = await api.storage.local.get("since");
  if (!since) await api.storage.local.set({ since: Date.now(), notified: [] });
});
api.runtime.onStartup?.addListener(() => api.alarms.create("check", { periodInMinutes: 30, delayInMinutes: 1 }));
api.alarms.onAlarm.addListener(a => { if (a.name === "check") check(); });

async function check() {
  let feed;
  try { feed = await (await fetch(FEED_URL, { cache: "no-cache" })).json(); } catch (_) { return; }
  const st = await api.storage.local.get(["profile", "since", "notified", "unseen", "links"]);
  const profile = st.profile || null, since = st.since || Date.now(), notified = new Set(st.notified || []), links = st.links || {};
  const bookable = e => e.seats === "OPEN" || e.seats === "LIMITED";
  const fresh = (feed.events || []).filter(e => e.found > since && !notified.has(e.id) && bookable(e) && (e.start ?? Infinity) > Date.now());
  const worth = fresh.map(e => ({ e, m: profile ? self.Match.match(e, profile).score : e.score }))
    .filter(({ e, m }) => (e.dontMiss && m >= self.Match.GOOD) || m >= 60)
    .sort((a, b) => (b.e.dontMiss ? 1 : 0) - (a.e.dontMiss ? 1 : 0) || b.m - a.m);
  for (const { e } of worth.slice(0, 3)) {
    const id = "ev-" + Math.random().toString(36).slice(2);
    links[id] = e.registerUrl || e.url;
    api.notifications.create(id, {
      type: "basic", iconUrl: "icon-128.png",
      title: (e.dontMiss ? "Apply early: " : "New: ") + e.title.slice(0, 80),
      message: e.dontMiss || (e.organiser ? "By " + e.organiser : "A new event that fits you"),
    });
  }
  if (worth.length > 3) api.notifications.create("summary-" + Date.now(), { type: "basic", iconUrl: "icon-128.png", title: "Eventually", message: `${worth.length - 3} more new events for you. Open Eventually to see them.` });
  worth.forEach(({ e }) => notified.add(e.id));
  const unseen = (st.unseen || 0) + worth.length;
  if (unseen) { api.action.setBadgeText({ text: String(Math.min(unseen, 99)) }); api.action.setBadgeBackgroundColor?.({ color: "#1f7be0" }); }
  // Keep only recent ids and links so storage stays small.
  await api.storage.local.set({ notified: [...notified].slice(-500), unseen, links: Object.fromEntries(Object.entries(links).slice(-100)) });
}

api.notifications.onClicked.addListener(async id => {
  const { links } = await api.storage.local.get("links");
  if (links && links[id]) api.tabs.create({ url: links[id] });
  else api.action.openPopup?.();
  api.notifications.clear(id);
});
