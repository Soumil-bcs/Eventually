// Personal matching and eligibility, ported from the Android app's core (Personal.kt, Eligibility.kt).
// Runs only in this browser: the profile never leaves it.
(function (root) {
  const AI = "Artificial intelligence and machine learning", SWE = "Software engineering", DATA = "Data science and analytics",
    CLOUD = "Cloud computing", SEC = "Cybersecurity", STARTUP = "Startups and product management",
    FIN = "Finance, fintech and quantitative trading", DESIGN = "Design and user experience", BIZ = "Business and consulting",
    MKT = "Marketing and communications", ACC = "Accounting and audit", LAW = "Law and legal careers",
    POLICY = "Public policy and government", HEALTH = "Healthcare and life sciences", ENG = "Engineering and hardware",
    GREEN = "Sustainability and energy", MEDIA = "Media, arts and humanities", EDU = "Education and social impact";
  const TOPICS = [AI, SWE, DATA, CLOUD, SEC, STARTUP, FIN, DESIGN, BIZ, MKT, ACC, LAW, POLICY, HEALTH, ENG, GREEN, MEDIA, EDU];

  const degreeTopics = [
    ["comput|software|information (systems|technology|engineering)|artificial|\\bai\\b|cyber|data science", [AI, SWE, DATA, CLOUD, SEC, STARTUP, DESIGN]],
    ["business|management|commerce|entrepreneur|marketing|real estate|hospitality|tourism", [BIZ, MKT, STARTUP, FIN, DATA]],
    ["accountan|accounting", [ACC, FIN, BIZ, DATA]],
    ["economics|finance|banking|actuarial|quantitative", [FIN, BIZ, DATA, POLICY]],
    ["\\blaw\\b|legal", [LAW, POLICY, BIZ]],
    ["electrical|electronic|mechanical|civil|chemical|aerospace|materials|engineering|robotic", [ENG, GREEN, DATA, AI, SWE]],
    ["biolog|bioscience|biomedical|medicine|nursing|pharmac|chemistry|food science|life science", [HEALTH, DATA, GREEN]],
    ["physics|mathemat|statistic", [DATA, AI, FIN, ENG, SWE]],
    ["design|architecture|interactive media|digital media|art", [DESIGN, MEDIA, MKT, STARTUP]],
    ["communication|journalism|media|english|literature|linguistic|history|philosophy|humanities|chinese|malay|tamil|language", [MEDIA, MKT, POLICY, EDU]],
    ["psycholog|sociolog|social work|social science|anthropolog", [EDU, HEALTH, POLICY, MEDIA, DESIGN]],
    ["political|public policy|international relations|global affairs|geograph", [POLICY, GREEN, EDU, LAW]],
    ["education|teaching", [EDU, MEDIA]],
    ["environment|sustainab", [GREEN, POLICY, ENG]],
  ].map(([r, t]) => [new RegExp(r, "i"), t]);
  const coreTopicsMap = [
    ["comput|software|information (systems|technology|engineering)|artificial|\\bai\\b|cyber|data science", [SWE, AI]],
    ["business|management|commerce|entrepreneur|marketing", [BIZ, FIN]],
    ["accountan|accounting", [ACC]],
    ["economics|finance|banking|actuarial|quantitative", [FIN]],
    ["electrical|electronic|mechanical|civil|chemical|aerospace|materials|robotic|mechatronic", [ENG]],
  ].map(([r, t]) => [new RegExp(r, "i"), t]);
  const common = new Set("bachelor bachelors science sciences studies engineering with and honours degree major minor second double specialisation the of in for technology systems design management".split(" "));

  const GOOD = 30, TOP = 50, MIN_SHOWN = 20;
  const GAINS = {
    HIRING: "Hiring and careers", MENTORSHIP: "Mentoring and career advice", COMPETITION: "Hackathons and competitions",
    SKILLS: "Hands-on skills", INDUSTRY: "Industry talks", NETWORKING: "Networking", CREDITS: "Free credits and perks",
  };
  const SLOTS = { WEEKDAY_DAY: "Weekday daytime", WEEKDAY_EVENING: "Weekday evenings", WEEKEND: "Weekends" };

  function sgt(ms) { // parts of a time in Singapore
    const d = new Date(ms + 8 * 3600e3);
    return { day: d.getUTCDay(), hour: d.getUTCHours(), year: d.getUTCFullYear(), date: d.getUTCDate(), month: d.getUTCMonth() };
  }
  function slotOf(e) {
    if (e.start == null) return null;
    const t = sgt(e.start), weekend = t.day === 0 || t.day === 6;
    if (e.allDay) return weekend ? "WEEKEND" : null;
    return weekend ? "WEEKEND" : t.hour >= 17 ? "WEEKDAY_EVENING" : "WEEKDAY_DAY";
  }
  const courses = p => [p.course || "", p.extra || ""].filter(Boolean).join(" | ");
  function fieldTopics(p) {
    const c = courses(p), out = new Set(p.topics || []);
    if (c) degreeTopics.forEach(([r, t]) => { if (r.test(c)) t.forEach(x => out.add(x)); });
    return out;
  }
  function coreTopics(p) {
    const c = courses(p), out = new Set();
    if (c) coreTopicsMap.forEach(([r, t]) => { if (r.test(c)) t.forEach(x => out.add(x)); });
    return out;
  }
  function courseWords(p) {
    return [...new Set(courses(p).split(/[^A-Za-z]+/).map(w => w.toLowerCase()).filter(w => w.length >= 5 && !common.has(w)))];
  }
  const esc = s => s.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");

  function match(e, p) {
    let s = e.score; const why = [];
    const flagship = e.flagship, competition = e.gains.some(g => g.type === "COMPETITION");
    if (e.score < MIN_SHOWN && !flagship) return { score: e.score, why: ["Not a career event"] };
    const interests = p.interests || [];
    if (interests.length && e.gains.length) {
      const hit = e.gains.map(g => g.type).filter(t => interests.includes(t));
      if (hit.length) { s += 12; why.push("You want " + GAINS[hit[0]].toLowerCase()); }
      else if (!flagship) { s -= 20; why.push("Not a kind of event you chose"); }
    }
    const text = e.title + " " + (e.description || "").slice(0, 3000);
    const w = courseWords(p).find(w => new RegExp("\\b" + esc(w) + "\\w*", "i").test(text));
    if (w) { s += 15; why.push("Mentions " + w); }
    const field = fieldTopics(p);
    if (field.size) {
      const hit = e.topics.filter(t => field.has(t)), hiring = e.gains.some(g => g.type === "HIRING"), core = coreTopics(p);
      if (hit.length) {
        const c = hit.find(t => core.has(t));
        if (c) { s += 18; why.push("Core to your degree (" + c.toLowerCase() + ")"); }
        else { s += 10; why.push("Fits your field (" + hit[0].toLowerCase() + ")"); }
      } else if (flagship) { }
      else if (!e.topics.length && !hiring) { s -= 25; why.push("Not linked to your field"); }
      else if (e.topics.length) { s -= 15; why.push("Mostly for other fields"); }
    }
    const free = p.freeTimes || [];
    if (free.length) {
      const slot = slotOf(e);
      if (slot && !free.includes(slot)) {
        const multiDay = e.end != null && e.start != null && e.end - e.start > 20 * 3600e3;
        if (!multiDay && !competition && !flagship) { s -= 20; why.push(SLOTS[slot] + ": you said you're usually busy"); }
      } else if (slot) why.push(SLOTS[slot] + ": you're free");
    }
    if (flagship) s = Math.max(s, TOP + 8);
    return { score: Math.max(0, Math.min(100, s)), why };
  }

  const UNIS = {
    NTU: /\b(ntu|nanyang technological university)\b/i, NUS: /\b(nus|national university of singapore)\b/i,
    SMU: /\b(smu|singapore management university)\b/i, SUTD: /\b(sutd|singapore university of technology and design)\b/i,
    SIT: /\b(sit|singapore institute of technology)\b/i, SUSS: /\b(suss|singapore university of social sciences)\b/i,
  };
  const FIELDS = {
    computing: ["computing", "computer science", "computer engineering", "information systems", "data science", "software"],
    engineering: ["engineering", "engineer"], stem: ["science", "engineering", "computing", "computer", "mathematics", "physics", "data"],
    business: ["business", "accountancy", "accounting", "finance", "economics"], law: ["law"], medicine: ["medicine", "medical"], design: ["design", "art"],
  };

  // Each rule comes from the feed as its label and the organiser's sentence; the label says what to compare.
  function ruleOk(label, p) {
    const y = p.year ? +p.year : null, years = +(p.courseYears || 4), now = sgt(Date.now()).year, L = label;
    let m;
    if ((m = L.match(/^(.+) students$/)) && m[1].split("/").every(k => UNIS[k])) {
      if (!p.university) return null;
      return m[1].split("/").some(k => k === p.university || UNIS[k].test(p.university));
    }
    if (L === "Singapore Citizens only") return p.citizenship ? p.citizenship === "SINGAPOREAN" : null;
    if (L === "Singapore Citizens and Permanent Residents only") return p.citizenship ? ["SINGAPOREAN", "PR"].includes(p.citizenship) : null;
    if ((m = L.match(/^Year (\d) and above$/))) return y ? y >= +m[1] : null;
    if ((m = L.match(/^Year (\d) to (\d)$/))) return y ? y >= Math.min(+m[1], +m[2]) && y <= Math.max(+m[1], +m[2]) : null;
    if ((m = L.match(/^Year (\d) only$/))) return y ? y === +m[1] : null;
    if (L === "Final-year students") return y ? y >= years : null;
    if (L === "Penultimate-year students") return y ? y === years - 1 : null;
    if (L === "First-year students") return y ? y === 1 : null;
    if ((m = L.match(/^Graduating (\d{4})(?: to (\d{4}))?$/))) { const g = p.gradYear ? +p.gradYear : null; return g ? g >= +m[1] && g <= +(m[2] || m[1]) : null; }
    const age = p.birthYear ? now - +p.birthYear : null;
    if ((m = L.match(/^Age (\d+)–(\d+)$/))) return age != null ? age >= +m[1] - 1 && age <= +m[2] : null;
    if ((m = L.match(/^Age (\d+)\+$/))) return age != null ? age >= +m[1] - 1 : null;
    if ((m = L.match(/^Age up to (\d+)$/))) return age != null ? age <= +m[1] : null;
    if (L === "Women only") return p.gender === "FEMALE" ? true : p.gender === "MALE" ? false : null;
    if (L === "Aimed at women") return p.gender === "FEMALE" ? true : null;
    if (L === "Postgraduates only") return p.course ? !!p.postgraduate : null;
    if (L === "Undergraduates only") return p.course ? !p.postgraduate : null;
    if (L === "Alumni only") return false;
    if ((m = L.match(/^(\w[\w ]*) students$/))) {
      const f = m[1].toLowerCase(), key = f.startsWith("comput") ? "computing" : f === "medical" ? "medicine" : f;
      const c = courses(p).toLowerCase();
      return c && (FIELDS[key] || []).some(x => c.includes(x)) ? true : null;
    }
    return null; // invite only, host approval and anything unknown: check with the organiser
  }
  function eligibility(e, p) {
    const rows = (e.rules || []).map(r => ({ label: r.label, quote: r.quote, ok: ruleOk(r.label, p) }));
    const status = rows.some(r => r.ok === false) ? "NO" : rows.some(r => r.ok === null) ? "CHECK" : "YES";
    return { status, rows };
  }

  root.Match = { match, eligibility, slotOf, sgt, TOPICS, GAINS, SLOTS, GOOD, TOP, MIN_SHOWN, UNIS };
})(typeof window !== "undefined" ? window : globalThis);
