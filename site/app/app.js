// Eventually for the web: reads the public event feed, matches it to the details saved in this browser.
(function () {
  "use strict";
  const FEED_URL = window.EVENTUALLY_FEED || "https://raw.githubusercontent.com/Soumil-bcs/Eventually/feed/events.json";
  const STORE = window.EVENTUALLY_STORE || {
    get: k => { try { return JSON.parse(localStorage.getItem("ev:" + k)); } catch (_) { return null; } },
    set: (k, v) => localStorage.setItem("ev:" + k, JSON.stringify(v)),
    clear: () => Object.keys(localStorage).filter(k => k.startsWith("ev:")).forEach(k => localStorage.removeItem(k)),
  };
  const M = window.Match;
  const SITE = window.EVENTUALLY_SITE || "../";
  const $ = s => document.querySelector(s);
  const esc = s => String(s ?? "").replace(/[&<>"']/g, c => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]));
  const safeUrl = u => /^https?:\/\//i.test(u || "") ? u : null;

  // ---------- icons (line style) ----------
  const P = {
    home: '<path d="M4 11 12 4l8 7v8.5H4z"/>', star: '<path d="m12 3.5 2.6 5.4 5.9.8-4.3 4.1 1 5.8L12 16.8l-5.2 2.8 1-5.8-4.3-4.1 5.9-.8z"/>',
    bolt: '<path d="M13 2 4 14h7l-1 8 9-12h-7l1-8z"/>', bookmark: '<path d="M6.5 3.5h11v17L12 16.5l-5.5 4z"/>',
    gear: '<circle cx="12" cy="12" r="3"/><path d="M12 2.5v3M12 18.5v3M2.5 12h3M18.5 12h3M5.3 5.3l2.1 2.1M16.6 16.6l2.1 2.1M5.3 18.7l2.1-2.1M16.6 7.4l2.1-2.1"/>',
    search: '<circle cx="11" cy="11" r="6.5"/><path d="m16 16 4.5 4.5"/>', back: '<path d="M15 5l-7 7 7 7"/>',
    check: '<path d="m5 12.5 4.5 4.5L19 7.5"/>', x: '<path d="M7 7l10 10M17 7 7 17"/>', help: '<path d="M9.3 9a2.8 2.8 0 1 1 3.9 2.6c-.8.4-1.2 1-1.2 1.9V14"/><circle cx="12" cy="18" r=".6"/>',
    cal: '<rect x="3.5" y="5" width="17" height="15.5" rx="3"/><path d="M3.5 10h17M8 3v4M16 3v4"/>', pin: '<path d="M12 21s-6.5-5.6-6.5-11a6.5 6.5 0 0 1 13 0c0 5.4-6.5 11-6.5 11z"/><circle cx="12" cy="10" r="2.3"/>',
    radar: '<circle cx="12" cy="12" r="9"/><path d="M12 12 18 6"/><path d="M12 7a5 5 0 1 0 5 5"/>', link: '<path d="M10 14a4 4 0 0 0 5.7 0l3-3a4 4 0 0 0-5.7-5.7l-1 1M14 10a4 4 0 0 0-5.7 0l-3 3a4 4 0 0 0 5.7 5.7l1-1"/>',
    share: '<path d="M12 3v12M7.5 7.5 12 3l4.5 4.5M5 13v6.5h14V13"/>', money: '<rect x="3" y="6" width="18" height="12" rx="2.5"/><circle cx="12" cy="12" r="2.5"/>',
    user: '<circle cx="12" cy="8" r="3.5"/><path d="M5 20a7 7 0 0 1 14 0"/>', moon: '<path d="M20 14.5A8 8 0 0 1 9.5 4a8 8 0 1 0 10.5 10.5z"/>',
    trash: '<path d="M5 7h14M10 11v6M14 11v6M6.5 7l1 13h9l1-13M9 7V4h6v3"/>', code: '<path d="m8.5 8-4 4 4 4M15.5 8l4 4-4 4"/>',
    phone: '<rect x="6.5" y="2.5" width="11" height="19" rx="2.8"/><path d="M10.5 18.5h3"/>', bulb: '<path d="M9 18h6M10 21h4M12 3a6 6 0 0 0-3.5 10.9c.6.5 1 1.2 1 2V16h5v-.1c0-.8.4-1.5 1-2A6 6 0 0 0 12 3z"/>',
    gift: '<rect x="3.5" y="9" width="17" height="11.5" rx="2"/><path d="M12 9v11.5M3.5 13h17M12 9c-2-4-6-4-6-1.5S9 9 12 9zm0 0c2-4 6-4 6-1.5S15 9 12 9z"/>',
    refresh: '<path d="M20 11a8 8 0 0 0-14.5-4.5L4 8M4 4v4h4M4 13a8 8 0 0 0 14.5 4.5L20 16M20 20v-4h-4"/>',
  };
  const icon = (n, cls = "") => `<svg class="ico ${cls}" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round">${P[n] || ""}</svg>`;

  const GAIN_COLOR = { HIRING: "--hire", MENTORSHIP: "--ment", COMPETITION: "--comp", SKILLS: "--skill", INDUSTRY: "--ind", NETWORKING: "--net", CREDITS: "--cred" };
  const GAIN_SHORT = { HIRING: "Hiring", MENTORSHIP: "Mentoring", COMPETITION: "Competition", SKILLS: "Skills", INDUSTRY: "Industry talk", NETWORKING: "Networking", CREDITS: "Perks" };
  const MONTHS = ["January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December"];
  const DAYS = ["Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday"];

  // ---------- state ----------
  const S = {
    feed: STORE.get("feed"), profile: STORE.get("profile"), saved: STORE.get("saved") || {},
    lastVisit: STORE.get("lastVisit") || 0, tab: "discover", q: "", kinds: [], sort: "soon", savedTab: "saved",
    theme: STORE.get("theme") || "auto", loading: false, error: null,
  };
  const prevVisit = S.lastVisit;
  STORE.set("lastVisit", Date.now());

  function applyTheme() {
    const dark = S.theme === "dark" || (S.theme === "auto" && matchMedia("(prefers-color-scheme: dark)").matches);
    document.documentElement.dataset.theme = dark ? "dark" : "light";
    document.querySelector('meta[name=theme-color]').content = dark ? "#07090c" : "#f3f6fa";
  }
  applyTheme();
  matchMedia("(prefers-color-scheme: dark)").addEventListener?.("change", applyTheme);

  // ---------- time words ----------
  function dayDiff(ms) {
    const a = M.sgt(ms), b = M.sgt(Date.now());
    return Math.round((Date.UTC(a.year, a.month, a.date) - Date.UTC(b.year, b.month, b.date)) / 864e5);
  }
  function until(ms) {
    if (ms == null) return "Date to be confirmed";
    const d = dayDiff(ms);
    if (d < 0) return "Started";
    if (d === 0) return "Today"; if (d === 1) return "Tomorrow";
    if (d < 14) return `In ${d} days`;
    if (d < 60) return `In ${Math.round(d / 7)} weeks`;
    return `In ${Math.round(d / 30)} months`;
  }
  function ago(ms) {
    const m = Math.max(1, Math.round((Date.now() - ms) / 60000));
    if (m < 60) return `${m} ${m === 1 ? "minute" : "minutes"} ago`;
    const h = Math.round(m / 60); if (h < 24) return `${h} ${h === 1 ? "hour" : "hours"} ago`;
    const d = Math.round(h / 24); return `${d} ${d === 1 ? "day" : "days"} ago`;
  }
  function timeText(ms) {
    const t = M.sgt(ms), d = new Date(ms + 8 * 3600e3);
    let h = d.getUTCHours(), mi = d.getUTCMinutes(); const ap = h >= 12 ? "pm" : "am"; h = h % 12 || 12;
    return `${h}${mi ? ":" + String(mi).padStart(2, "0") : ""}${ap}`;
  }
  function fullDate(e) {
    if (e.start == null) return "Date to be confirmed";
    const t = M.sgt(e.start);
    return `${DAYS[t.day]} ${t.date} ${MONTHS[t.month]}${e.allDay ? "" : ", " + timeText(e.start)}${e.end && !e.allDay && dayDiff(e.end) === dayDiff(e.start) ? " to " + timeText(e.end) : ""}`;
  }

  // ---------- data ----------
  async function load(force) {
    S.loading = true; render();
    try {
      const r = await fetch(FEED_URL + (force ? "?t=" + Date.now() : ""), { cache: "no-cache" });
      if (!r.ok) throw new Error("HTTP " + r.status);
      const f = await r.json();
      if (!Array.isArray(f.events)) throw new Error("Unexpected feed");
      S.feed = f; STORE.set("feed", f); S.error = null;
    } catch (e) { S.error = S.feed ? "Couldn't refresh. Showing the events saved on this device." : "Couldn't load events. Check your connection and try again."; }
    S.loading = false; render();
  }
  const events = () => (S.feed && S.feed.events) || [];
  const now = () => Date.now();
  const bookable = e => e.seats === "OPEN" || e.seats === "LIMITED";
  const visible = e => (e.end ?? e.start ?? now()) >= now() - 2 * 3600e3;
  const isNew = e => prevVisit && e.found > prevVisit;
  const matchOf = e => S.profile ? M.match(e, S.profile) : { score: e.score, why: [] };

  function filtered(list) {
    const q = S.q.trim().toLowerCase();
    return list.filter(e => (!q || (e.title + " " + (e.organiser || "") + " " + (e.venue || "") + " " + e.topics.join(" ")).toLowerCase().includes(q))
      && (!S.kinds.length || e.gains.some(g => S.kinds.includes(g.type))));
  }
  function sorted(list) {
    const by = { soon: (a, b) => (a.start ?? 9e15) - (b.start ?? 9e15), match: (a, b) => matchOf(b).score - matchOf(a).score, found: (a, b) => b.found - a.found };
    return [...list].sort(by[S.sort] || by.soon);
  }

  // ---------- pieces ----------
  // Date colour runs from green (today) through teal to blue (a month or more away).
  // Same seven steps as the Android app and the website: d0 today, d1 tomorrow, d2 2-3 days,
  // d3 4-7 days, d4 8-14 days, d5 15-30 days, d6 more than 30 days.
  function nearStep(d) { return d <= 0 ? 0 : d === 1 ? 1 : d <= 3 ? 2 : d <= 7 ? 3 : d <= 14 ? 4 : d <= 30 ? 5 : 6; }
  function dateTile(e) {
    if (e.start == null) return `<div class="date"><div class="band tbc">To be set</div><div class="d">?</div><div class="m">Date</div></div>`;
    const d = dayDiff(e.start), t = M.sgt(e.start);
    return `<div class="date"><div class="band d${nearStep(d)}">${esc(until(e.start))}</div><div class="d">${t.date}</div><div class="m">${MONTHS[t.month]}</div></div>`;
  }
  function card(e, opts = {}) {
    const m = matchOf(e), place = e.online ? "Online" : (e.venue || e.address || "Venue to be confirmed");
    const when = e.start == null ? "Date to be confirmed" : `${DAYS[M.sgt(e.start).day]}${e.allDay ? "" : " " + timeText(e.start)}`;
    const tags = e.gains.slice(0, 3).map(g => `<span class="tag" style="color:var(${GAIN_COLOR[g.type]})">${GAIN_SHORT[g.type]}</span>`).join("");
    const fresh = isNew(e) || opts.showFound ? `<span class="tag found">${icon("radar")}${isNew(e) ? "New · " : ""}found ${ago(e.found)}</span>` : "";
    const free = e.free ? `<span class="tag" style="color:var(--good)">Free</span>` : "";
    const apply = opts.apply && e.dontMiss ? `<div class="apply">${icon("bolt")}${esc(e.dontMiss)}</div>` : "";
    const why = opts.why && m.why.length ? `<div class="why">${esc(m.why.slice(0, 2).join(" · "))}</div>` : "";
    return `<button class="ev" data-id="${esc(e.id)}">${dateTile(e)}<div class="body"><div class="t">${esc(e.title)}</div>
      <div class="meta">${esc(when)} · ${esc(place)}</div>${apply}${why}<div class="tags">${fresh}${free}${tags}</div></div>
      <div class="score" title="How well it fits you">${m.score}</div></button>`;
  }
  const listHtml = (list, opts, empty) => list.length
    ? `<div class="list">${list.slice(0, 150).map(e => card(e, opts)).join("")}</div>`
    : `<div class="empty">${icon("radar")}<div>${empty}</div></div>`;
  function header(title, sub, right = "") {
    return `<header class="top"><div class="tb"><h1>${title}<span class="sub">${sub}</span></h1>${right}</div></header>`;
  }
  const updated = () => S.loading ? "Checking for new events…" : S.feed ? `Updated ${ago(S.feed.generated)}` : "";
  const refreshBtn = `<button class="round" data-act="refresh" aria-label="Refresh">${icon("refresh")}</button>`;
  const errorNote = () => S.error ? `<div class="note">${esc(S.error)}</div>` : "";

  // ---------- screens ----------
  function discover() {
    const all = events().filter(visible);
    // Full, closed and waitlist-only events are never recommended.
    const list = sorted(filtered(all.filter(e => bookable(e) && (S.profile ? matchOf(e).score >= M.MIN_SHOWN : true))));
    const newCount = all.filter(e => isNew(e) && bookable(e)).length;
    const kinds = Object.keys(GAIN_SHORT).map(k => `<button class="chip ${S.kinds.includes(k) ? "on" : ""}" data-kind="${k}">${GAIN_SHORT[k]}</button>`).join("");
    const sorts = [["soon", "Soonest"], ["match", "Best for you"], ["found", "Newest found"]];
    return header("Discover", updated(), refreshBtn) + errorNote()
      + (newCount ? `<div class="banner">${icon("radar")}<div><b>${newCount} new since your last visit</b><span>Marked with a "New" tag.</span></div></div>` : "")
      + `<label class="search">${icon("search")}<input id="q" placeholder="Search events, organisers or topics" value="${esc(S.q)}" autocomplete="off"></label>`
      + segmented("sort", sorts, S.sort) + `<div class="chips">${kinds}</div>`
      + listHtml(list, { why: S.sort === "match" }, "No events match. Try fewer filters.");
  }
  function forYou() {
    if (!S.profile) return header("For you", "") + `<div class="note"><b>Tell Eventually about you</b> to see events ranked for your course, your year and your free time.</div><button class="btn primary" data-act="setup">Set up in a minute</button>`;
    const list = events().filter(visible).map(e => [e, matchOf(e)]).filter(([e, m]) => m.score >= M.GOOD && bookable(e)).sort((a, b) => b[1].score - a[1].score).map(x => x[0]);
    return header("For you", `${esc(S.profile.course || "Your details")}${S.profile.year ? " · Year " + esc(S.profile.year) : ""}`, refreshBtn) + errorNote()
      + listHtml(list, { why: true }, "Nothing strong yet. New events are checked every 30 minutes.");
  }
  function dontMiss() {
    const list = events().filter(e => visible(e) && e.dontMiss && bookable(e) && (!S.profile || matchOf(e).score >= M.GOOD)).sort((a, b) => b.found - a.found);
    return header("Don't miss", "Apply early: limited places and close deadlines", refreshBtn) + errorNote()
      + listHtml(list, { apply: true, showFound: true }, "Nothing urgent right now.");
  }
  function savedScreen() {
    const ids = Object.keys(S.saved), byId = new Map(events().map(e => [e.id, e]));
    const all = ids.map(id => byId.get(id) || S.saved[id].e).filter(Boolean);
    const going = all.filter(e => S.saved[e.id]?.going);
    const upcoming = all.filter(e => (e.end ?? e.start ?? now()) >= now()), past = all.filter(e => !upcoming.includes(e));
    const tab = S.savedTab;
    const list = tab === "going" ? going.filter(e => upcoming.includes(e)) : tab === "past" ? past : upcoming;
    const ics = tab === "going" && list.length ? `<button class="btn" style="width:100%;margin:12px 0" data-act="ics-all">${icon("cal")}Add all to my calendar</button>` : "";
    return header("Saved", `${upcoming.length} upcoming · ${going.filter(e => upcoming.includes(e)).length} going`)
      + segmented("saved", [["saved", "Saved"], ["going", "Going"], ["past", "Past"]], tab) + ics
      + listHtml(list.sort((a, b) => (a.start ?? 9e15) - (b.start ?? 9e15)), {}, tab === "past" ? "Events you saved will move here once they are over." : "Tap the bookmark on any event to keep it here.");
  }
  function settings() {
    const p = S.profile;
    const row = (act, ic, t, s) => `<button class="setrow" data-act="${act}"><span class="ri">${icon(ic)}</span><span><b>${t}</b><span>${s}</span></span></button>`;
    const themeName = { auto: "Same as this device", dark: "Dark", light: "Light" }[S.theme];
    return header("Settings", "")
      + `<div class="card">${row("setup", "user", "Your details", p ? esc([p.university, p.course, p.year && "Year " + p.year].filter(Boolean).join(" · ")) : "Not set up yet")}</div>`
      + `<div class="section">${icon("bulb")}Look</div><div class="card">${row("theme", "moon", "Theme", themeName)}</div>`
      + (window.EVENTUALLY_EXT ? "" : `<div class="section">${icon("bolt")}Alerts</div><div class="note"><b>This web app does not send alerts.</b> It only shows new events when you open it, and nothing happens while it is closed. To get an alert the moment an event worth applying for appears, use the Android app or the browser extension below.</div>`)
      + `<div class="section">${icon("phone")}Get it on your devices</div><div class="card">`
      + row("install", "phone", "Add to your home screen", "Works like an app on iPhone and Android")
      + `<a class="setrow" href="${SITE}#install" target="_blank" style="color:inherit;text-decoration:none"><span class="ri">${icon("phone")}</span><span><b>Android app</b><span>Background checks and instant alerts</span></span></a>`
      + `<a class="setrow" href="${SITE}#extension" target="_blank" style="color:inherit;text-decoration:none"><span class="ri">${icon("bolt")}</span><span><b>Browser extension</b><span>Desktop alerts for Chrome, Edge and Firefox</span></span></a></div>`
      + `<div class="section">${icon("radar")}About</div><div class="card">`
      + `<a class="setrow" href="https://github.com/Soumil-bcs" target="_blank" style="color:inherit;text-decoration:none"><span class="ri">${icon("user")}</span><span><b>Made by Soumil</b><span>github.com/Soumil-bcs</span></span></a>`
      + `<a class="setrow" href="https://github.com/Soumil-bcs/Eventually" target="_blank" style="color:inherit;text-decoration:none"><span class="ri">${icon("code")}</span><span><b>Source code</b><span>See how Eventually works on GitHub</span></span></a>`
      + row("clear", "trash", "Delete my data", "Removes your details and saved events from this browser") + `</div>`
      + `<p class="hint" style="margin:16px 6px">Your details and saved events are kept only in this browser. Events come from public listings and are checked every 30 minutes${S.feed ? `, across ${S.feed.sourceCount} sources` : ""}.</p>`;
  }
  function segmented(name, opts, val) {
    return `<div class="seg" data-seg="${name}"><span class="ind"></span>${opts.map(([k, l]) => `<button class="${k === val ? "on" : ""}" data-val="${k}">${l}</button>`).join("")}</div>`;
  }

  // ---------- detail ----------
  function openDetail(id, push = true) {
    const e = events().find(x => x.id === id) || S.saved[id]?.e; if (!e) return;
    const m = matchOf(e), el = M.eligibility(e, S.profile || {}), sv = S.saved[e.id];
    const img = safeUrl(e.image) ? `<img class="hero-img" src="${esc(e.image)}" alt="" loading="lazy" referrerpolicy="no-referrer">` : "";
    const statusLine = { YES: ["ok", "check", "You can attend"], NO: ["no", "x", "You may not be able to attend"], CHECK: ["check", "help", "Check with the organiser"] }[el.status];
    const elig = el.rows.length ? el.rows.map(r => {
      const [c, i, s] = r.ok === true ? ["ok", "check", "You meet this"] : r.ok === false ? ["no", "x", "You don't meet this"] : ["check", "help", S.profile ? "Check with the organiser" : "Add your details to check this"];
      return `<div class="row"><span class="ri ${c}">${icon(i)}</span><div><b>${esc(r.label)}</b><span class="s">${s}</span>${r.quote ? `<q>${esc(r.quote)}</q>` : ""}</div></div>`;
    }).join("") : `<div class="row"><span class="ri ok">${icon("check")}</span><div><b>No limits found</b><span class="s">The listing doesn't say who can attend.</span></div></div>`;
    const seat = { FULL: "Fully booked", WAITLIST: "Waitlist only", LIMITED: "Few places left", OPEN: "" }[e.seats] || "";
    const price = e.free ? "Free" : e.price || (e.free === false ? "Paid" : "Price not stated");
    const gains = e.gains.map(g => `<div class="row"><span class="ri" style="color:var(${GAIN_COLOR[g.type]})">${icon(g.type === "COMPETITION" ? "star" : g.type === "CREDITS" ? "gift" : g.type === "HIRING" ? "user" : "bulb")}</span><div><b>${M.GAINS[g.type]}</b><span class="s">${esc(g.reason)}</span></div></div>`).join("");
    const reg = safeUrl(e.registerUrl) || safeUrl(e.url);
    $("#detail").innerHTML = `<div class="shell"><header class="top"><div class="tb"><button class="round" data-act="close" aria-label="Back">${icon("back")}</button><h1></h1>
        <button class="round" data-act="share" data-id="${esc(e.id)}" aria-label="Share">${icon("share")}</button></div></header>
      ${img}<div class="d-title">${esc(e.title)}</div>
      ${e.dontMiss ? `<div class="banner">${icon("bolt")}<div><b>Apply early</b><span>${esc(e.dontMiss)}</span></div></div>` : ""}
      ${seat ? `<div class="banner">${icon("x")}<div><b>${seat}</b><span>Shown as the organiser's page reported it when last checked.</span></div></div>` : ""}
      <div class="card">
        <div class="row"><span class="ri">${icon("cal")}</span><div><b>${esc(fullDate(e))}</b><span class="s">${esc(until(e.start))}</span></div></div>
        <div class="row"><span class="ri">${icon("pin")}</span><div><b>${esc(e.online ? "Online" : e.venue || "Venue to be confirmed")}</b>${e.address && !e.online ? `<span class="s">${esc(e.address)}</span>` : ""}</div></div>
        <div class="row"><span class="ri">${icon("money")}</span><div><b>${esc(price)}</b>${e.organiser ? `<span class="s">By ${esc(e.organiser)}</span>` : ""}</div></div>
        <div class="row"><span class="ri">${icon("star")}</span><div><b>${m.score} out of 100 for you</b><span class="s">${esc((m.why.length ? m.why : ["General career value " + e.score]).join(" · "))}</span></div></div>
      </div>
      <div class="actions">
        ${reg ? `<a class="btn primary" href="${esc(reg)}" target="_blank" rel="noopener">${icon("link")}Open the event page to register</a>` : ""}
        <button class="btn ${sv ? "on" : ""}" data-act="save" data-id="${esc(e.id)}">${icon("bookmark")}${sv ? "Saved" : "Save"}</button>
        <button class="btn ${sv?.going ? "on" : ""}" data-act="going" data-id="${esc(e.id)}">${icon("check")}${sv?.going ? "Going" : "I'm going"}</button>
        ${e.start != null ? `<button class="btn" style="grid-column:1/-1" data-act="ics" data-id="${esc(e.id)}">${icon("cal")}Add to my calendar</button>` : ""}
      </div>
      <div class="section">${icon(statusLine[1])}Can you attend? ${esc(statusLine[2])}</div><div class="card">${elig}</div>
      ${gains ? `<div class="section">${icon("bulb")}What you gain</div><div class="card">${gains}</div>` : ""}
      ${e.prep && e.prep.length ? `<div class="section">${icon("check")}How to prepare</div><div class="card">${e.prep.map(t => `<div class="row"><span class="ri">${icon("check")}</span><div><span class="s">${esc(t)}</span></div></div>`).join("")}</div>` : ""}
      ${e.description ? `<div class="card"><details class="col"><summary>About this event</summary><div class="desc">${esc(e.description)}</div></details></div>` : ""}
      <p class="hint" style="margin:14px 6px">Found ${ago(e.found)} on ${esc(e.sources.join(", "))}. Always check details on the organiser's page.</p></div>`;
    if (push) { $("#detail").scrollTop = 0; history.pushState({ d: id }, ""); }
    $("#detail").classList.add("open");
  }
  function closeOverlays() { $("#detail").classList.remove("open"); $("#page").classList.remove("open"); }
  addEventListener("popstate", closeOverlays);

  // ---------- setup ----------
  function openSetup() {
    const p = S.profile || {}, opt = (v, cur, l) => `<option value="${esc(v)}" ${String(cur ?? "") === String(v) ? "selected" : ""}>${esc(l || v)}</option>`;
    const unis = [["NTU", "Nanyang Technological University (NTU)"], ["NUS", "National University of Singapore (NUS)"], ["SMU", "Singapore Management University (SMU)"], ["SUTD", "Singapore University of Technology and Design (SUTD)"], ["SIT", "Singapore Institute of Technology (SIT)"], ["SUSS", "Singapore University of Social Sciences (SUSS)"], ["Other", "Other or not at university"]];
    const chk = (name, v, l, on) => `<label class="chip ${on ? "on" : ""}"><input type="checkbox" name="${name}" value="${v}" ${on ? "checked" : ""} hidden>${l}</label>`;
    $("#page").innerHTML = `<div class="shell"><header class="top"><div class="tb"><button class="round" data-act="close" aria-label="Back">${icon("back")}</button><h1>Your details<span class="sub">Kept only in this browser</span></h1></div></header>
      <form class="form" id="setup">
        <label class="field"><span>University</span><select name="university"><option value="">Choose your university</option>${unis.map(([v, l]) => opt(v, p.university, l)).join("")}</select></label>
        <label class="field"><span>Course</span><input name="course" list="courses" value="${esc(p.course || "")}" placeholder="For example, Computer Science"></label>
        <datalist id="courses">${["Computer Science", "Computer Engineering", "Data Science and Artificial Intelligence", "Information Systems", "Business", "Accountancy", "Economics", "Business Analytics", "Electrical and Electronic Engineering", "Mechanical Engineering", "Aerospace Engineering", "Civil Engineering", "Chemical Engineering", "Materials Engineering", "Robotics and Mechatronics", "Mathematics", "Physics", "Biological Sciences", "Biomedical Engineering", "Law", "Communication Studies", "Psychology", "Design and Media", "Architecture"].map(c => `<option value="${c}">`).join("")}</datalist>
        <label class="field"><span>Year of study</span><select name="year"><option value="">Choose your year</option>${[1, 2, 3, 4, 5].map(y => opt(y, p.year, "Year " + y)).join("")}</select></label>
        <label class="field"><span>Citizenship</span><select name="citizenship"><option value="">Prefer not to say</option>${opt("SINGAPOREAN", p.citizenship, "Singapore Citizen")}${opt("PR", p.citizenship, "Singapore Permanent Resident")}${opt("INTERNATIONAL", p.citizenship, "International student")}</select></label>
        <div class="field"><span>What do you want from events?</span><div class="checks">${Object.keys(M.GAINS).map(k => chk("interests", k, M.GAINS[k], (p.interests || []).includes(k))).join("")}</div><span class="hint">Leave all off to see everything.</span></div>
        <div class="field"><span>When are you usually free?</span><div class="checks">${Object.keys(M.SLOTS).map(k => chk("freeTimes", k, M.SLOTS[k], (p.freeTimes || []).includes(k))).join("")}</div></div>
        <div class="card"><details class="col"><summary>More details for eligibility checks (optional)</summary><div class="form" style="padding:0 14px 14px">
          <label class="field"><span>Second major, minor or double degree</span><input name="extra" value="${esc(p.extra || "")}" placeholder="For example, Business"></label>
          <label class="field"><span>Usual length of your degree</span><select name="courseYears">${[3, 4, 5].map(y => opt(y, p.courseYears || 4, y + " years")).join("")}</select></label>
          <label class="field"><span>Year you graduate</span><input name="gradYear" inputmode="numeric" value="${esc(p.gradYear || "")}" placeholder="For example, 2030"></label>
          <label class="field"><span>Year you were born</span><input name="birthYear" inputmode="numeric" value="${esc(p.birthYear || "")}" placeholder="For example, 2004"></label>
          <label class="field"><span>Gender</span><select name="gender"><option value="">Prefer not to say</option>${opt("MALE", p.gender, "Male")}${opt("FEMALE", p.gender, "Female")}${opt("OTHER", p.gender, "Non-binary or other")}</select></label>
          <label class="field" style="display:flex;gap:10px;align-items:center"><input type="checkbox" name="postgraduate" ${p.postgraduate ? "checked" : ""} style="width:auto"><span>I'm a postgraduate student</span></label>
        </div></details></div>
        <button class="btn primary" type="submit">${icon("check")}Save my details</button>
      </form></div>`;
    $("#page").scrollTop = 0; $("#page").classList.add("open"); history.pushState({ p: 1 }, "");
    $("#setup").addEventListener("change", ev => { if (ev.target.type === "checkbox" && ev.target.parentElement.classList.contains("chip")) ev.target.parentElement.classList.toggle("on", ev.target.checked); });
    $("#setup").addEventListener("submit", ev => {
      ev.preventDefault(); const f = new FormData(ev.target), g = n => (f.get(n) || "").toString().trim() || null;
      S.profile = { university: g("university"), course: g("course"), year: g("year"), citizenship: g("citizenship"), extra: g("extra"), courseYears: g("courseYears"),
        gradYear: g("gradYear"), birthYear: g("birthYear"), gender: g("gender"), postgraduate: !!f.get("postgraduate"), interests: f.getAll("interests"), freeTimes: f.getAll("freeTimes") };
      STORE.set("profile", S.profile); history.back(); toast("Saved. Events are now ranked for you."); S.tab = "foryou"; render();
    });
  }

  // ---------- calendar file ----------
  function icsFor(list) {
    const f = ms => new Date(ms).toISOString().replace(/[-:]/g, "").replace(/\.\d{3}/, "");
    const t = s => String(s || "").replace(/\\/g, "\\\\").replace(/[,;]/g, m => "\\" + m).replace(/\n/g, "\\n");
    const body = list.filter(e => e.start != null).map(e => [
      "BEGIN:VEVENT", "UID:" + btoa(unescape(encodeURIComponent(e.id))).slice(0, 60) + "@eventually", "DTSTAMP:" + f(Date.now()),
      "DTSTART:" + f(e.start), "DTEND:" + f(e.end || e.start + 2 * 3600e3), "SUMMARY:" + t(e.title),
      "LOCATION:" + t(e.online ? "Online" : [e.venue, e.address].filter(Boolean).join(", ")), "URL:" + (safeUrl(e.url) || ""),
      "DESCRIPTION:" + t((safeUrl(e.registerUrl) || safeUrl(e.url) || "") + "\n\nSaved with Eventually"),
      "BEGIN:VALARM", "TRIGGER:-PT1H", "ACTION:DISPLAY", "DESCRIPTION:" + t(e.title), "END:VALARM", "END:VEVENT"].join("\r\n"));
    return ["BEGIN:VCALENDAR", "VERSION:2.0", "PRODID:-//Eventually//EN", ...body, "END:VCALENDAR"].join("\r\n");
  }
  function download(name, text) {
    const a = document.createElement("a"); a.href = URL.createObjectURL(new Blob([text], { type: "text/calendar" })); a.download = name;
    document.body.appendChild(a); a.click(); setTimeout(() => { URL.revokeObjectURL(a.href); a.remove(); }, 1000);
  }

  // ---------- render ----------
  const TABS = [["discover", "home", "Discover"], ["foryou", "star", "For you"], ["early", "bolt", "Don't miss"], ["saved", "bookmark", "Saved"], ["settings", "gear", "Settings"]];
  function render() {
    const screen = { discover, foryou: forYou, early: dontMiss, saved: savedScreen, settings }[S.tab]();
    const early = events().filter(e => visible(e) && e.dontMiss && bookable(e) && isNew(e)).length;
    const focus = document.activeElement?.id === "q" ? document.activeElement.selectionStart : null;
    $("#root").innerHTML = `<div class="shell">${screen}</div><nav class="pill">${TABS.map(([k, i, l]) =>
      `<button class="${S.tab === k ? "on" : ""}" data-tab="${k}" aria-label="${l}">${icon(i)}<span>${l}</span>${k === "early" && early ? `<span class="badge">${early}</span>` : ""}</button>`).join("")}</nav>`;
    document.querySelectorAll(".seg").forEach(placeIndicator);
    if (focus != null) { const q = $("#q"); q.focus(); q.setSelectionRange(focus, focus); }
  }
  function placeIndicator(seg) {
    const on = seg.querySelector("button.on"), ind = seg.querySelector(".ind"); if (!on) return;
    ind.style.left = on.offsetLeft + "px"; ind.style.width = on.offsetWidth + "px";
  }
  function toast(t) { const el = $("#toast"); el.textContent = t; el.classList.add("show"); clearTimeout(toast.h); toast.h = setTimeout(() => el.classList.remove("show"), 2400); }
  function saveToggle(id, going) {
    const e = events().find(x => x.id === id) || S.saved[id]?.e; if (!e) return;
    const cur = S.saved[id];
    if (going) S.saved[id] = { e, going: !(cur && cur.going) };
    else if (cur) delete S.saved[id]; else S.saved[id] = { e, going: false };
    STORE.set("saved", S.saved);
    toast(going ? (S.saved[id].going ? "Marked as going" : "No longer going") : (S.saved[id] ? "Saved" : "Removed from saved"));
    openDetailRefresh(id); render();
  }
  function openDetailRefresh(id) { if ($("#detail").classList.contains("open")) openDetail(id, false); }

  // ---------- events ----------
  document.addEventListener("click", ev => {
    const t = ev.target.closest("[data-tab],[data-id].ev,[data-act],[data-kind],.seg button"); if (!t) return;
    if (t.dataset.tab) { S.tab = t.dataset.tab; render(); scrollTo({ top: 0 }); return; }
    if (t.classList.contains("ev")) return openDetail(t.dataset.id);
    if (t.dataset.kind) { const k = t.dataset.kind; S.kinds = S.kinds.includes(k) ? S.kinds.filter(x => x !== k) : [...S.kinds, k]; render(); return; }
    if (t.parentElement?.classList.contains("seg")) { const seg = t.parentElement.dataset.seg; if (seg === "sort") S.sort = t.dataset.val; else S.savedTab = t.dataset.val; render(); return; }
    const a = t.dataset.act, id = t.dataset.id;
    if (a === "close") history.back();
    else if (a === "refresh") load(true);
    else if (a === "setup") openSetup();
    else if (a === "save") saveToggle(id, false);
    else if (a === "going") saveToggle(id, true);
    else if (a === "ics") { const e = events().find(x => x.id === id) || S.saved[id]?.e; download("event.ics", icsFor([e])); toast("Open the file to add it to your calendar"); }
    else if (a === "ics-all") { download("eventually-going.ics", icsFor(Object.values(S.saved).filter(x => x.going).map(x => events().find(e => e.id === x.e.id) || x.e))); toast("Open the file to add them to your calendar"); }
    else if (a === "share") { const e = events().find(x => x.id === id) || S.saved[id]?.e; const url = safeUrl(e.registerUrl) || safeUrl(e.url);
      if (navigator.share) navigator.share({ title: e.title, url }).catch(() => {}); else navigator.clipboard?.writeText(url).then(() => toast("Link copied")); }
    else if (a === "theme") { S.theme = { auto: "dark", dark: "light", light: "auto" }[S.theme]; STORE.set("theme", S.theme); applyTheme(); render(); }
    else if (a === "clear") { if (confirm("Delete your details and saved events from this browser? This can't be undone.")) { STORE.clear(); location.reload(); } }
    else if (a === "install") {
      const ios = /iphone|ipad|ipod/i.test(navigator.userAgent);
      if (window.__installPrompt) { window.__installPrompt.prompt(); window.__installPrompt = null; }
      else toast(ios ? "In Safari, tap Share, then Add to Home Screen" : "Use your browser menu, then Install or Add to Home screen");
    }
  });
  document.addEventListener("error", ev => { if (ev.target.classList?.contains("hero-img")) ev.target.remove(); }, true);
  document.addEventListener("input", ev => { if (ev.target.id === "q") { S.q = ev.target.value; render(); } });
  addEventListener("beforeinstallprompt", e => { e.preventDefault(); window.__installPrompt = e; });
  addEventListener("resize", () => document.querySelectorAll(".seg").forEach(placeIndicator));
  document.addEventListener("visibilitychange", () => { if (!document.hidden && S.feed && Date.now() - S.feed.generated > 20 * 60e3) load(); });

  if ("serviceWorker" in navigator && location.protocol === "https:" && !window.EVENTUALLY_EXT) navigator.serviceWorker.register("sw.js").catch(() => {});
  render();
  load();
  if (!S.profile) setTimeout(() => { if (!S.profile) toast("Tip: set up your details in Settings for a personal ranking"); }, 1500);
})();
