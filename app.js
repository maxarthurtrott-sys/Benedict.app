import { FILM_CHECKLIST_KEY, initFilmChecklist } from "./film-checklist.js";
import { askBenedict, localDate, planDay, reminderCalendar } from "./planner.js";
import { shippingOrders } from "./olven.js";
import { parseICS } from "./ics-parser.js";

const OUTDOOR_KEYWORDS = ["mow", "mowing", "lawn", "garden", "wash car", "bike ride", "hike"];
const RAIN_KEYWORDS = ["rain", "thunderstorm", "drizzle", "shower"];
const STUDY_KEYWORDS = ["test", "exam", "zkouška", "zkouska", "quiz", "písemka", "pisemka", "prubka", "zápočet", "zapocet"];
const STORAGE_KEY = "benedict_settings";
const TASKS_KEY = "benedict_tasks";
const TRACKERS_KEY = "benedict_trackers";
const CORS_PROXY = "https://corsproxy.io/?url=";

let calendarError = null;
let calendarSource = "";
let lastCalendarCheck = 0;

const els = {
  settingsBtn: document.getElementById("settingsBtn"),
  closeSettings: document.getElementById("closeSettings"),
  openSettingsLink: document.getElementById("openSettingsLink"),
  settingsOverlay: document.getElementById("settingsOverlay"),
  setupNotice: document.getElementById("setupNotice"),
  briefText: document.getElementById("briefText"),
  speakBtn: document.getElementById("speakBtn"),
  weatherRow: document.getElementById("weatherRow"),
  weatherTemp: document.getElementById("weatherTemp"),
  weatherNote: document.getElementById("weatherNote"),
  timeline: document.getElementById("timeline"),
  calendarList: document.getElementById("calendarList"),
  taskList: document.getElementById("taskList"),
  taskInput: document.getElementById("taskInput"),
  addTaskBtn: document.getElementById("addTaskBtn"),
  newsList: document.getElementById("newsList"),
  trackerList: document.getElementById("trackerList"),
  addTrackerBtn: document.getElementById("addTrackerBtn"),
  tabs: document.querySelectorAll(".tab"),
  panels: document.querySelectorAll(".panel"),
  saveBtn: document.getElementById("saveBtn"),
  savedNote: document.getElementById("savedNote"),
  testVoiceBtn: document.getElementById("testVoiceBtn"),
  trackerDetailOverlay: document.getElementById("trackerDetailOverlay"),
  closeTrackerDetail: document.getElementById("closeTrackerDetail"),
  detailTitle: document.getElementById("detailTitle"),
  detailChart: document.getElementById("detailChart"),
  detailStats: document.getElementById("detailStats"),
  detailHistory: document.getElementById("detailHistory"),
};

const settingsFields = ["weatherKey", "cityName", "icsUrl", "calendarSyncUrl", "homeStop", "newsTopics", "stocksApiKey", "stockSymbols", "stockHoldings"];

/* ---------- storage ---------- */
function getSettings() {
  try {
    const raw = localStorage.getItem(STORAGE_KEY);
    return raw ? { ...defaultSettings(), ...JSON.parse(raw) } : defaultSettings();
  } catch {
    return defaultSettings();
  }
}
function defaultSettings() {
  return {
    weatherKey: "", cityName: "", icsUrl: "", calendarSyncUrl: "", homeStop: "", newsTopics: "",
    autoSpeak: false, voiceName: "", rate: 1, useProxy: false,
    stocksApiKey: "", stockSymbols: "", stockHoldings: "",
  };
}
function saveSettings(values) {
  localStorage.setItem(STORAGE_KEY, JSON.stringify(values));
}
function getTasks() {
  try {
    const tasks = JSON.parse(localStorage.getItem(TASKS_KEY)) || [];
    let changed = false;
    tasks.forEach((t) => {
      if (!t.id) { t.id = Date.now().toString() + Math.random().toString(36).slice(2, 6); changed = true; }
    });
    if (changed) setTasks(tasks);
    return tasks;
  } catch {
    return [];
  }
}
function setTasks(tasks) {
  localStorage.setItem(TASKS_KEY, JSON.stringify(tasks));
}

/* ---------- tabs ---------- */
els.tabs.forEach((tab) => {
  tab.addEventListener("click", () => {
    els.tabs.forEach((t) => t.classList.remove("active"));
    els.panels.forEach((p) => p.classList.remove("active"));
    tab.classList.add("active");
    document.getElementById(`tab-${tab.dataset.tab}`).classList.add("active");
  });
});

/* ---------- settings sheet ---------- */
function openSettings() {
  const s = getSettings();
  settingsFields.forEach((f) => {
    const el = document.getElementById(f);
    if (el) el.value = s[f] || "";
  });
  document.getElementById("autoSpeak").checked = !!s.autoSpeak;
  document.getElementById("useProxy").checked = !!s.useProxy;
  document.getElementById("rate").value = s.rate || 1;
  document.getElementById("holdingsError").classList.add("hidden");
  populateVoices(s.voiceName);
  els.settingsOverlay.classList.remove("hidden");
}
function closeSettings() {
  els.settingsOverlay.classList.add("hidden");
}
els.settingsBtn.addEventListener("click", openSettings);
els.openSettingsLink.addEventListener("click", (e) => { e.preventDefault(); openSettings(); });
els.closeSettings.addEventListener("click", closeSettings);

els.testVoiceBtn.addEventListener("click", () => {
  const voiceName = document.getElementById("voiceSelect").value || "";
  const rate = parseFloat(document.getElementById("rate").value) || 1;
  speak("Good morning. Here's how I sound.", { voiceName, rate });
});

function populateVoices(selected) {
  const select = document.getElementById("voiceSelect");
  const voices = speechSynthesis.getVoices();
  select.innerHTML = `<option value="">Auto (most natural available)</option>`;
  voices.forEach((v) => {
    const opt = document.createElement("option");
    opt.value = v.name;
    opt.textContent = `${v.name} (${v.lang})`;
    select.appendChild(opt);
  });
  if (selected) select.value = selected;
}
if ("speechSynthesis" in window) {
  speechSynthesis.onvoiceschanged = () => populateVoices(getSettings().voiceName);
}

els.saveBtn.addEventListener("click", () => {
  const values = getSettings();
  settingsFields.forEach((f) => {
    const el = document.getElementById(f);
    if (el) values[f] = el.value.trim();
  });
  values.autoSpeak = document.getElementById("autoSpeak").checked;
  values.useProxy = document.getElementById("useProxy").checked;
  values.voiceName = document.getElementById("voiceSelect").value || "";
  values.rate = parseFloat(document.getElementById("rate").value) || 1;
  const holdingsError = document.getElementById("holdingsError");
  try {
    readHoldings(values.stockHoldings);
  } catch (error) {
    holdingsError.textContent = error.message;
    holdingsError.classList.remove("hidden");
    document.getElementById("stockHoldings").focus();
    return;
  }
  holdingsError.classList.add("hidden");
  delete values.newsApiKey;
  saveSettings(values);
  els.savedNote.classList.remove("hidden");
  setTimeout(() => els.savedNote.classList.add("hidden"), 1500);
  setTimeout(() => { closeSettings(); loadAndRender(); }, 500);
});

/* ---------- data fetching ---------- */
async function fetchWeather(settings) {
  if (!settings.weatherKey || !settings.cityName) return null;
  const url = `https://api.openweathermap.org/data/2.5/forecast?q=${encodeURIComponent(settings.cityName)}&units=metric&appid=${settings.weatherKey}`;
  try {
    const res = await fetch(url, roomPC ? { signal: AbortSignal.timeout(8000) } : undefined);
    if (!res.ok) throw new Error("weather fetch failed");
    return await res.json();
  } catch (e) {
    console.error(e);
    return null;
  }
}

const CALENDAR_FILE_KEY = "benedict_calendar_file";
const calendarFile = document.getElementById("calendarFile");
const calendarFileStatus = document.getElementById("calendarFileStatus");
const removeCalendarFile = document.getElementById("removeCalendarFile");

function showCalendarFileStatus() {
  const imported = Boolean(localStorage.getItem(CALENDAR_FILE_KEY));
  calendarFileStatus.textContent = imported ? "An imported calendar is saved on this device." : "";
  removeCalendarFile.classList.toggle("hidden", !imported);
}

async function importCalendarFile(event) {
  const picker = event.currentTarget;
  const file = picker.files[0];
  if (!file) return;
  try {
    const raw = await file.text();
    parseICS(raw);
    localStorage.setItem(CALENDAR_FILE_KEY, raw);
    showCalendarFileStatus();
    loadAndRender();
  } catch {
    const message = "Could not import this file. Check that it is an .ics calendar and fits in device storage.";
    calendarFileStatus.textContent = message;
    document.getElementById("calendarSource").textContent = message;
  } finally {
    picker.value = "";
  }
}
calendarFile.addEventListener("change", importCalendarFile);
document.getElementById("calendarTabFile").addEventListener("change", importCalendarFile);
document.getElementById("calendarSettings").addEventListener("click", () => {
  openSettings();
  document.getElementById("calendarSyncUrl").focus();
});
removeCalendarFile.addEventListener("click", () => {
  localStorage.removeItem(CALENDAR_FILE_KEY);
  showCalendarFileStatus();
  loadAndRender();
});
showCalendarFileStatus();

async function fetchCalendar(settings, importedCalendar) {
  const link = settings.calendarSyncUrl || settings.icsUrl;
  let error = "";
  if (link) {
    try {
      const url = new URL(link);
      const sync = Boolean(settings.calendarSyncUrl);
      if (sync ? (url.origin !== "https://script.google.com" || !/^\/macros\/s\/[\w-]+\/exec$/.test(url.pathname))
        : !["https:", "http:"].includes(url.protocol)) {
        throw new Error("Check the calendar link in Settings.");
      }
      const localFeed = roomPC && !sync && url.origin === "https://calendar.google.com"
        && url.pathname.startsWith("/calendar/ical/") && url.pathname.endsWith("/basic.ics");
      const proxy = !sync && !localFeed && settings.useProxy && !/\/private-[^/]+\//i.test(url.pathname);
      const target = localFeed ? "/api/feed" : proxy ? CORS_PROXY + encodeURIComponent(url.href) : url.href;
      const response = await fetch(target, {
        ...(localFeed ? { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ url: url.href }) } : {}),
        signal: AbortSignal.timeout(8000), cache: "no-store", referrerPolicy: "no-referrer",
      }).catch(() => { throw new Error("Benedict could not reach the calendar link."); });
      if (!response.ok) throw new Error(`${proxy ? "The calendar proxy" : "The calendar server"} returned HTTP ${response.status}.`);
      let raw;
      if (sync || localFeed) {
        const payload = await response.json().catch(() => ({}));
        if (typeof payload?.ics !== "string") {
          throw new Error("Google live sync did not return a calendar. Check the deployment link, key, and script settings.");
        }
        raw = payload.ics;
      } else {
        raw = await response.text();
      }
      const events = parseICS(raw);
      return { events, source: sync ? "Synced from Google Calendar." : "Updated from your calendar link." };
    } catch (failure) {
      error = failure.message;
    }
  }
  if (importedCalendar) {
    try {
      return { events: parseICS(importedCalendar), source: error
        ? `${error} Showing your last .ics import.`
        : "Showing your imported .ics file." };
    } catch {
      return { events: [], error: "Could not read the imported calendar. Import a fresh .ics file." };
    }
  }
  return { events: [], error: error && `${error} Connect live sync or import an .ics file from Calendar.` };
}

function readHoldings(text) {
  const holdings = new Map();
  for (const [index, raw] of String(text || "").split(/\r?\n/).entries()) {
    if (!raw.trim()) continue;
    const [ticker, shares, cost, ...extra] = raw.split(",").map((part) => part.trim());
    const symbol = ticker.toUpperCase();
    const quantity = Number(shares);
    const averageCost = Number(cost);
    if (!/^[A-Z][A-Z0-9.-]{0,14}$/.test(symbol) || !shares || !cost || extra.length
      || !Number.isFinite(quantity) || quantity <= 0 || !Number.isFinite(averageCost)
      || averageCost < 0 || !Number.isFinite(quantity * averageCost)) {
      throw new Error(`Line ${index + 1} needs a ticker, positive share count, and average cost of zero or more.`);
    }
    if (holdings.has(symbol)) throw new Error(`Enter one combined position for ${symbol}.`);
    holdings.set(symbol, { symbol, quantity, averageCost });
  }
  return holdings;
}

const dollars = new Intl.NumberFormat(undefined, { style: "currency", currency: "USD" });
const signedDollars = new Intl.NumberFormat(undefined, { style: "currency", currency: "USD", signDisplay: "exceptZero" });

async function fetchStocks(settings, holdings) {
  if (!settings.stocksApiKey) return [];
  const watchlist = settings.stockSymbols.split(",").map((s) => s.trim().toUpperCase()).filter(Boolean);
  const symbols = new Set([...holdings.keys(), ...watchlist]);
  const results = [];
  for (const symbol of symbols) {
    try {
      const url = new URL("https://finnhub.io/api/v1/quote");
      url.search = new URLSearchParams({ symbol, token: settings.stocksApiKey });
      const res = await fetch(url, { signal: AbortSignal.timeout(6000) });
      if (!res.ok) continue;
      const data = await res.json();
      if (Number.isFinite(data.c) && data.c > 0) {
        results.push({ symbol, price: data.c, changePercent: Number.isFinite(data.dp) ? data.dp : 0 });
      }
    } catch (e) {
      console.error(e);
    }
  }
  return results;
}

function portfolioSummary(holdings, stocks) {
  const prices = new Map(stocks.map((stock) => [stock.symbol, stock.price]));
  const positions = Array.from(holdings.values(), (holding) => {
    const price = prices.get(holding.symbol);
    return {
      ...holding, price,
      gain: price === undefined ? undefined : (price - holding.averageCost) * holding.quantity,
      value: price === undefined ? undefined : price * holding.quantity,
    };
  });
  const quoted = positions.filter((position) => position.price !== undefined);
  const gain = quoted.reduce((total, position) => total + position.gain, 0);
  const value = quoted.reduce((total, position) => total + position.value, 0);
  return { positions, quoted, gain, value };
}

function renderPortfolio(portfolio, hasKey) {
  const panel = document.getElementById("portfolio");
  panel.replaceChildren();
  if (!portfolio.positions.length) {
    panel.textContent = "Add your holdings to see their value and unrealized gains.";
    return;
  }
  const summary = document.createElement("p");
  summary.textContent = !hasKey ? "Add a Finnhub API key to see quotes." : portfolio.quoted.length
    ? `${dollars.format(portfolio.value)} value · ${signedDollars.format(portfolio.gain)} unrealized gain/loss`
      + (portfolio.positions.length !== portfolio.quoted.length ? " (positions with quotes only)" : "")
    : "Quotes are currently unavailable.";
  panel.append(summary);
  for (const { symbol, quantity, averageCost, price, gain } of portfolio.positions) {
    const row = document.createElement("p");
    row.className = "assistant-item";
    row.textContent = `${symbol} · ${quantity} shares at ${dollars.format(averageCost)} average cost · `
      + (price === undefined ? "Quote unavailable" : `${dollars.format(price)} per share · ${signedDollars.format(gain)} unrealized`);
    panel.append(row);
  }
  const note = document.createElement("p");
  note.className = "hint";
  note.textContent = "USD estimates based on the latest available quotes, before fees and taxes.";
  panel.append(note);
}

document.getElementById("stockSettings").addEventListener("click", () => {
  openSettings();
  document.getElementById("stockHoldings").focus();
});

function syncStockTrackers(stocks) {
  if (!stocks.length) return;
  const trackers = getTrackers();
  const today = todayKey();
  stocks.forEach(({ symbol, price, changePercent }) => {
    let t = trackers.find((x) => x.id === "stock-" + symbol);
    if (!t) {
      t = { id: "stock-" + symbol, name: symbol, type: "stock", unit: "$", entries: [] };
      trackers.push(t);
    }
    t.dayChange = changePercent;
    const existing = t.entries.find((e) => e.date === today);
    if (existing) existing.value = price;
    else t.entries.push({ date: today, value: price });
  });
  setTrackers(trackers);
}

async function fetchNews(settings) {
  const topics = settings.newsTopics.split(",").map((topic) => topic.trim()).filter(Boolean).slice(0, 6);
  try {
    const searches = topics.length ? topics : [""];
    const feeds = await Promise.allSettled(searches.map(async (topic) => {
      const url = new URL("https://hn.algolia.com/api/v1/search");
      url.search = new URLSearchParams(topic
        ? { query: topic, tags: "story", hitsPerPage: "5" }
        : { tags: "front_page", hitsPerPage: "6" });
      if (topic) {
        const weekAgo = Math.floor(Date.now() / 1000) - 7 * 86400;
        url.searchParams.set("numericFilters", `created_at_i>${weekAgo}`);
      }
      const response = await fetch(url, { signal: AbortSignal.timeout(6000) });
      if (!response.ok) throw new Error("Hacker News is unavailable");
      return (await response.json()).hits || [];
    }));
    if (feeds.every((feed) => feed.status === "rejected")) return null;
    const hits = feeds.flatMap((feed) => feed.status === "fulfilled" ? feed.value : []);
    const unique = new Map(hits.filter((hit) => hit.title && hit.objectID).map((hit) => [hit.objectID, hit]));
    return Array.from(unique.values()).slice(0, 6).map((hit) => ({
      title: hit.title,
      source: "Hacker News",
      url: `https://news.ycombinator.com/item?id=${encodeURIComponent(hit.objectID)}`,
    }));
  } catch (error) {
    console.error(error);
    return null;
  }
}

function willRainToday(weatherJson) {
  if (!weatherJson || !weatherJson.list) return null;
  const now = Date.now();
  const in24h = now + 24 * 60 * 60 * 1000;
  return weatherJson.list.find((slot) => {
    const t = slot.dt * 1000;
    if (t < now || t > in24h) return false;
    const desc = (slot.weather?.[0]?.main || "").toLowerCase();
    return RAIN_KEYWORDS.some((k) => desc.includes(k));
  }) || null;
}

function clothingSuggestion(tempC) {
  if (tempC == null) return "";
  if (tempC <= 2) return "Bundle up — proper winter-coat weather.";
  if (tempC <= 8) return "Wear a warm jacket today.";
  if (tempC <= 15) return "A light jacket or hoodie should do.";
  if (tempC <= 22) return "Comfortable in a t-shirt, maybe a light layer for the evening.";
  return "Shorts-and-t-shirt weather.";
}

function buildBriefing(events, rainSlot, weatherJson, stocks, news, portfolio) {
  const lines = [];
  const currentTemp = weatherJson?.list?.[0]?.main?.temp;
  if (currentTemp != null) {
    lines.push(`It's ${Math.round(currentTemp)}°C right now.`);
    const suggestion = clothingSuggestion(currentTemp);
    if (suggestion) lines.push(suggestion);
  }

  const upcoming = events.filter((e) => e.start > new Date());
  const next = upcoming[0];
  if (next) lines.push(`Next up: ${next.title} at ${formatTime(next.start)}.`);
  else if (!events.length && calendarSource && !calendarError) lines.push("Nothing left on the calendar for today.");

  if (rainSlot) {
    lines.push(`Rain's expected around ${formatTime(new Date(rainSlot.dt * 1000))} — grab an umbrella.`);
    const clash = upcoming.find((e) => OUTDOOR_KEYWORDS.some((k) => e.title.toLowerCase().includes(k)));
    if (clash) lines.push(`"${clash.title}" might clash with that rain — worth moving it.`);
  }

  const tomorrowKey = (() => {
    const d = new Date();
    d.setDate(d.getDate() + 1);
    return d.toISOString().slice(0, 10);
  })();
  const studyEvent = events.find(
    (e) => e.start.toISOString().slice(0, 10) === tomorrowKey && STUDY_KEYWORDS.some((k) => e.title.toLowerCase().includes(k))
  );
  if (studyEvent) lines.push(`Heads up — "${studyEvent.title}" is tomorrow. Might be worth studying tonight.`);

  if (stocks && stocks.length) {
    const stockLine = stocks.map((s) => `${s.symbol} $${s.price.toFixed(2)} (${s.changePercent > 0 ? "+" : ""}${s.changePercent.toFixed(1)}%)`).join(", ");
    lines.push(`Stocks: ${stockLine}.`);
  }

  if (portfolio.quoted.length) {
    const partial = portfolio.quoted.length < portfolio.positions.length ? " for positions with quotes" : "";
    lines.push(`Your holdings are worth ${dollars.format(portfolio.value)}${partial}, with an unrealized gain or loss of ${signedDollars.format(portfolio.gain)}.`);
  }

  if (news && news.length) {
    lines.push(`Top story: "${news[0].title}" — ${news[0].source}.`);
  }

  return lines.join(" ");
}

function formatTime(date) {
  return date.toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" });
}
function escapeHtml(str) {
  const d = document.createElement("div");
  d.textContent = str;
  return d.innerHTML;
}

function renderTimeline(container, events, emptyMsg, isError) {
  container.innerHTML = "";
  const now = new Date();
  const upcoming = events.filter((event) => event.start > now || event.end > now).slice(0, 8);
  const dayFormat = new Intl.DateTimeFormat(undefined, { weekday: "short", month: "short", day: "numeric" });
  if (!upcoming.length) {
    container.innerHTML = `<div class="${isError ? "error-state" : "empty-state"}">${emptyMsg}</div>`;
    return;
  }
  for (const e of upcoming) {
    const row = document.createElement("div");
    row.className = "event";
    const startDay = localDate(e.start);
    const day = startDay === localDate(now) ? "Today" : dayFormat.format(e.start);
    const time = e.allDay ? "All day" : formatTime(e.start);
    row.innerHTML = `<div><span class="event-title">${escapeHtml(e.title || "Untitled event")}</span>
      <time class="event-time" datetime="${e.allDay ? startDay : e.start.toISOString()}">${day} · ${time}</time></div>`;
    container.appendChild(row);
  }
}

function renderTasks() {
  const tasks = getTasks();
  const active = tasks.filter((task) => !task.done).sort((a, b) => {
    const dateFor = (task) => task.due || (task.plannedAt && localDate(new Date(task.plannedAt))) || "9999";
    return dateFor(a).localeCompare(dateFor(b));
  });
  els.taskList.innerHTML = "";
  if (!active.length) {
    els.taskList.innerHTML = `<div class="empty-state">No open tasks.</div>`;
    return;
  }
  active.forEach((t) => {
    const row = document.createElement("button");
    row.type = "button";
    row.className = "task-item";
    row.setAttribute("aria-label", `Mark ${t.text} complete`);
    row.innerHTML = `<span class="task-check"></span><span>${escapeHtml(t.text)}${t.due ? ` · due ${escapeHtml(t.due)}` : ""}${t.plannedAt ? ` · planned ${escapeHtml(new Date(t.plannedAt).toLocaleString())}` : ""}</span>`;
    row.addEventListener("click", () => {
      const all = getTasks();
      const target = all.find((x) => x.id === t.id);
      if (target) target.done = true;
      setTasks(all);
      renderTasks();
      if (planOpened) renderDayPlan();
    });
    els.taskList.appendChild(row);
  });
}

els.addTaskBtn.addEventListener("click", addTask);
els.taskInput.addEventListener("keydown", (e) => { if (e.key === "Enter") addTask(); });
function addTask() {
  const text = els.taskInput.value.trim();
  if (!text) return;
  savePlannedTask({ text });
  els.taskInput.value = "";
}

function renderNews(settings, news) {
  els.newsList.innerHTML = "";
  for (const article of news || []) {
    const row = document.createElement("p");
    const link = document.createElement("a");
    try {
      const url = new URL(article.url);
      if (url.protocol !== "https:" && url.protocol !== "http:") continue;
      link.href = url.href;
    } catch { continue; }
    link.target = "_blank";
    link.rel = "noopener noreferrer";
    link.textContent = article.title;
    row.append(link, article.source ? ` · ${article.source}` : "");
    els.newsList.append(row);
  }
  if (els.newsList.children.length) return;
  const note = document.createElement("div");
  note.className = "empty-state";
  note.textContent = news === undefined ? "Loading headlines…" : news === null ? "Hacker News is unavailable right now."
    : settings.newsTopics ? "No recent Hacker News stories for those topics." : "No headlines available.";
  els.newsList.appendChild(note);
}

/* ---------- voice ---------- */
function pickBestVoice() {
  const voices = speechSynthesis.getVoices();
  const preferredKeywords = ["Natural", "Neural", "Enhanced", "Premium", "Google US English", "Google UK English", "Aria", "Guy", "Jenny"];
  for (const kw of preferredKeywords) {
    const match = voices.find((v) => v.name.includes(kw));
    if (match) return match;
  }
  return voices.find((v) => v.lang && v.lang.startsWith("en")) || voices[0] || null;
}

function speak(text, settings) {
  if (!("speechSynthesis" in window)) return;
  speechSynthesis.cancel();
  const utter = new SpeechSynthesisUtterance(text);
  utter.rate = settings.rate || 1;
  let voice = null;
  if (settings.voiceName) {
    voice = speechSynthesis.getVoices().find((v) => v.name === settings.voiceName);
  }
  if (!voice) voice = pickBestVoice();
  if (voice) utter.voice = voice;
  speechSynthesis.speak(utter);
}
function buildSpokenReport(briefing, tasks) {
  const parts = ["Hello.", briefing];
  const open = tasks.filter((t) => !t.done);
  if (open.length) {
    parts.push(`You've got ${open.length} open task${open.length > 1 ? "s" : ""}: ${open.slice(0, 5).map((t) => t.text).join(", ")}.`);
  }
  return parts.join(" ");
}

/* ---------- Life tracker stats & charts ---------- */
function daysAgoKey(n) {
  const d = new Date();
  d.setDate(d.getDate() - n);
  return d.toISOString().slice(0, 10);
}

function computeStreak(entries) {
  const dates = new Set(entries.map((e) => e.date));
  let streak = 0;
  for (let i = 0; ; i++) {
    if (dates.has(daysAgoKey(i))) streak++;
    else break;
  }
  return streak;
}
function countInLastNDays(entries, n) {
  const cutoff = daysAgoKey(n - 1);
  return entries.filter((e) => e.date >= cutoff).length;
}

function shortDate(d) {
  const [y, m, day] = d.split("-").map(Number);
  return new Date(y, m - 1, day).toLocaleDateString(undefined, { day: "numeric", month: "short" });
}
function lineChartSVG(entries, unit, big) {
  const recent = big ? entries.slice(-60) : entries.slice(-14);
  if (recent.length < 2) {
    return `<div class="chart-empty">Log a couple more entries to see a trend line.</div>`;
  }
  const h = big ? 150 : 72, u = unit ? " " + unit : "";
  const vals = recent.map((e) => e.value);
  const min = Math.min(...vals), max = Math.max(...vals), range = max - min || 1;
  const fmt = (v) => (Math.round(v * 10) / 10) + u;
  const px = (i) => (i / (recent.length - 1)) * 100, py = (v) => 100 - ((v - min) / range) * 100;
  const pts = recent.map((e, i) => `${px(i).toFixed(2)},${py(e.value).toFixed(2)}`).join(" ");
  const dots = recent.map((e, i) => {
    const sz = i === recent.length - 1 ? 9 : 5;
    return `<i style="position:absolute;left:${px(i)}%;top:${py(e.value)}%;width:${sz}px;height:${sz}px;margin:-${sz / 2}px 0 0 -${sz / 2}px;border-radius:50%;background:#B08A52"></i>`;
  }).join("");
  const lbl = "font:10px 'JetBrains Mono',monospace;color:#7C8695";
  return `<div style="display:flex;gap:6px;${lbl}">
    <div style="display:flex;flex-direction:column;justify-content:space-between;text-align:right;min-width:54px;height:${h}px"><span>${fmt(max)}</span><span>${fmt((max + min) / 2)}</span><span>${fmt(min)}</span></div>
    <div style="flex:1;min-width:0">
      <div style="position:relative;height:${h}px;margin:0 6px;border-left:1px solid #2E3A4A;border-bottom:1px solid #2E3A4A">
        <svg viewBox="0 0 100 100" preserveAspectRatio="none" style="position:absolute;inset:0;width:100%;height:100%"><polyline points="${pts}" fill="none" stroke="#B08A52" stroke-width="2" vector-effect="non-scaling-stroke" stroke-linejoin="round"/></svg>${dots}
      </div>
      <div style="display:flex;justify-content:space-between;margin-top:5px"><span>${shortDate(recent[0].date)}</span><span>${shortDate(recent[Math.round((recent.length - 1) / 2)].date)}</span><span>${shortDate(recent[recent.length - 1].date)}</span></div>
    </div></div>
    <div class="chart-caption"><span>${recent.length} entries</span></div>`;
}

function barChartSVG(entries, big) {
  const dayCount = big ? 30 : 14;
  const days = Array.from({ length: dayCount }, (_, i) => dayCount - 1 - i).map((n) => daysAgoKey(n));
  const dateSet = new Set(entries.map((e) => e.date));
  const w = big ? 320 : 280, h = big ? 140 : 64, gap = big ? 3 : 4;
  const barW = (w - gap * (days.length - 1)) / days.length;
  const bars = days.map((d, i) => {
    const done = dateSet.has(d);
    const x = i * (barW + gap);
    const barH = done ? h - 10 : 6;
    const y = h - barH;
    return `<rect x="${x.toFixed(1)}" y="${y}" width="${barW.toFixed(1)}" height="${barH}" rx="2.5" fill="${done ? "#B08A52" : "#2A3542"}" />`;
  }).join("");
  const svg = `<svg viewBox="0 0 ${w} ${h}" class="tracker-chart" preserveAspectRatio="none">${bars}</svg>`;
  const doneCount = days.filter((d) => dateSet.has(d)).length;
  const caption = `${days[0]} → ${days[days.length - 1]}`;
  return `${svg}<div class="chart-caption"><span>${caption}</span><span>${doneCount}/${days.length} days</span></div>`;
}

function defaultTrackers() {
  return [
    { id: "weight", name: "Weight", type: "number", unit: "kg", entries: [] },
    { id: "exercise", name: "Exercise", type: "tally", entries: [] },
    { id: "reading", name: "Reading", type: "tally", entries: [] },
    { id: "dogwalk", name: "Walk the dog", type: "tally", entries: [] },
    { id: "biking", name: "Biking", type: "tally", entries: [] },
  ];
}
function getTrackers() {
  try {
    const raw = localStorage.getItem(TRACKERS_KEY);
    if (!raw) {
      const seeded = defaultTrackers();
      setTrackers(seeded);
      return seeded;
    }
    return JSON.parse(raw);
  } catch {
    return defaultTrackers();
  }
}
function setTrackers(trackers) {
  localStorage.setItem(TRACKERS_KEY, JSON.stringify(trackers));
}
function todayKey() {
  return new Date().toISOString().slice(0, 10);
}

function renderLife() {
  const trackers = getTrackers();
  els.trackerList.innerHTML = "";

  trackers.forEach((t) => {
    const card = document.createElement("div");
    card.className = "tracker-card";

    let statsHtml, chartHtml, actionHtml;

    if (t.type === "number") {
      const sorted = [...t.entries].sort((a, b) => a.date.localeCompare(b.date));
      const latest = sorted[sorted.length - 1];
      const first = sorted[0];
      const change = latest && first && sorted.length > 1 ? (latest.value - first.value) : null;
      statsHtml = latest
        ? `Latest: <strong>${latest.value}${t.unit ? " " + t.unit : ""}</strong>` +
          (change !== null ? ` &nbsp;•&nbsp; Change: ${change > 0 ? "+" : ""}${change.toFixed(1)}${t.unit ? " " + t.unit : ""}` : "")
        : "No entries yet.";
      chartHtml = lineChartSVG(sorted, t.unit);
      actionHtml = `<button class="tracker-btn" data-action="log-number" data-id="${t.id}">Log ${escapeHtml(t.name.toLowerCase())}</button>`;
    } else {
      const loggedToday = t.entries.some((e) => e.date === todayKey());
      const week = countInLastNDays(t.entries, 7);
      const month = countInLastNDays(t.entries, 30);
      const streak = computeStreak(t.entries);
      statsHtml = `This week: <strong>${week}/7</strong> &nbsp;•&nbsp; Streak: <strong>${streak}d</strong> &nbsp;•&nbsp; 30d: <strong>${month}</strong>`;
      chartHtml = barChartSVG(t.entries);
      actionHtml = `<button class="tracker-btn ${loggedToday ? "done" : ""}" data-action="toggle-tally" data-id="${t.id}">${loggedToday ? "Logged today ✓" : "Log today"}</button>`;
    }

    card.innerHTML = `
      <div class="tracker-header">
        <span class="tracker-name">${escapeHtml(t.name)}</span>
        <div class="tracker-actions">
          <button data-action="rename" data-id="${t.id}" title="Rename">✎</button>
          <button data-action="delete" data-id="${t.id}" title="Delete">✕</button>
        </div>
      </div>
      <div class="tracker-summary">${statsHtml}</div>
      ${chartHtml}
      <div class="tracker-action-row">${actionHtml}</div>
    `;

    card.addEventListener("click", () => openTrackerDetail(t.id));
    els.trackerList.appendChild(card);
  });

  els.trackerList.querySelectorAll("button[data-action]").forEach((btn) => {
    btn.addEventListener("click", (e) => {
      e.stopPropagation();
      handleTrackerAction(btn.dataset.action, btn.dataset.id);
    });
  });
}

function openTrackerDetail(id) {
  const trackers = getTrackers();
  const t = trackers.find((x) => x.id === id);
  if (!t) return;
  els.detailTitle.textContent = t.name;
  const sorted = [...t.entries].sort((a, b) => a.date.localeCompare(b.date));

  if (t.type === "number") {
    els.detailChart.innerHTML = lineChartSVG(sorted, t.unit, true);
    const values = sorted.map((e) => e.value);
    if (values.length) {
      const latest = values[values.length - 1];
      const min = Math.min(...values), max = Math.max(...values);
      const avg = (values.reduce((a, b) => a + b, 0) / values.length).toFixed(1);
      els.detailStats.innerHTML = `Latest: <strong>${latest}${t.unit ? " " + t.unit : ""}</strong> &nbsp;•&nbsp; Min: <strong>${min}</strong> &nbsp;•&nbsp; Max: <strong>${max}</strong> &nbsp;•&nbsp; Avg: <strong>${avg}</strong>`;
    } else {
      els.detailStats.innerHTML = "No entries yet.";
    }
    els.detailHistory.innerHTML = sorted.slice().reverse().map(
      (e) => `<div class="history-row"><span>${e.date}</span><span>${e.value}${t.unit ? " " + t.unit : ""}</span></div>`
    ).join("") || `<div class="empty-state">No entries yet.</div>`;
  } else {
    els.detailChart.innerHTML = barChartSVG(t.entries, true);
    const week = countInLastNDays(t.entries, 7);
    const month = countInLastNDays(t.entries, 30);
    const streak = computeStreak(t.entries);
    els.detailStats.innerHTML = `This week: <strong>${week}/7</strong> &nbsp;•&nbsp; Streak: <strong>${streak}d</strong> &nbsp;•&nbsp; 30d total: <strong>${month}</strong> &nbsp;•&nbsp; All-time: <strong>${t.entries.length}</strong>`;
    els.detailHistory.innerHTML = sorted.slice().reverse().map(
      (e) => `<div class="history-row"><span>${e.date}</span><span>✓</span></div>`
    ).join("") || `<div class="empty-state">No entries yet.</div>`;
  }

  els.trackerDetailOverlay.classList.remove("hidden");
}
els.closeTrackerDetail.addEventListener("click", () => els.trackerDetailOverlay.classList.add("hidden"));

function handleTrackerAction(action, id) {
  const trackers = getTrackers();
  const t = trackers.find((x) => x.id === id);
  if (!t) return;

  if (action === "rename") {
    const name = prompt("Rename tracker", t.name);
    if (!name || !name.trim()) return;
    t.name = name.trim();
    setTrackers(trackers);
    renderLife();
  } else if (action === "delete") {
    if (!confirm(`Delete "${t.name}" and its history? This can't be undone.`)) return;
    setTrackers(trackers.filter((x) => x.id !== id));
    renderLife();
  } else if (action === "log-number") {
    const val = prompt(`Log ${t.name}${t.unit ? " (" + t.unit + ")" : ""}`);
    if (val === null || val.trim() === "") return;
    const num = parseFloat(val.replace(",", "."));
    if (isNaN(num)) { alert("That doesn't look like a number."); return; }
    const today = todayKey();
    const existing = t.entries.find((e) => e.date === today);
    if (existing) existing.value = num;
    else t.entries.push({ date: today, value: num });
    setTrackers(trackers);
    renderLife();
  } else if (action === "toggle-tally") {
    const today = todayKey();
    const idx = t.entries.findIndex((e) => e.date === today);
    if (idx >= 0) t.entries.splice(idx, 1);
    else t.entries.push({ date: today });
    setTrackers(trackers);
    renderLife();
  }
}

els.addTrackerBtn.addEventListener("click", () => {
  const name = prompt("Tracker name (e.g. Weight, Yoga, Guitar practice)");
  if (!name || !name.trim()) return;
  const isNumber = confirm(
    "Is this a NUMBER you log (like weight)?\n\nOK = number tracker\nCancel = simple day-log (like exercise, reading)"
  );
  let unit = "";
  if (isNumber) unit = prompt("Unit (optional, e.g. kg, lbs)") || "";
  const trackers = getTrackers();
  trackers.push({
    id: Date.now().toString(),
    name: name.trim(),
    type: isNumber ? "number" : "tally",
    unit: unit.trim(),
    entries: [],
  });
  setTrackers(trackers);
  renderLife();
});

/* ---------- main render ---------- */
let renderVersion = 0;
const roomPC = location.origin === "http://127.0.0.1:8765";
let roomCalendar = { google: false, events: [] };

function withRoomEvents(calendar) {
  if (!roomCalendar.events.length && !roomCalendar.google) return calendar;
  const unique = new Map();
  for (const event of [...calendar.events, ...roomCalendar.events]) {
    unique.set(event.title + ":" + event.start.getTime(), event);
  }
  return {
    events: Array.from(unique.values()).sort((a, b) => a.start - b.start),
    source: [calendar.source, roomCalendar.google ? "Google Calendar via Room." : "Includes local Room events."].filter(Boolean).join(" "),
    error: roomCalendar.google ? "" : calendar.error,
  };
}

async function loadAndRender({ announce = true } = {}) {
  const version = ++renderVersion;
  lastCalendarCheck = Date.now();
  const settings = getSettings();
  const importedCalendar = localStorage.getItem(CALENDAR_FILE_KEY);
  const hasCalendar = Boolean(roomCalendar.google || importedCalendar || settings.calendarSyncUrl || settings.icsUrl);
  const missingSetup = !settings.weatherKey || !hasCalendar;
  els.setupNotice.classList.toggle("hidden", !missingSetup);

  renderTasks();
  renderNews(settings);
  renderLife();

  let holdings;
  try { holdings = readHoldings(settings.stockHoldings); }
  catch { holdings = new Map(); }
  const extraSources = Promise.all([fetchStocks(settings, holdings), fetchNews(settings)]);
  const [weatherJson, calendar] = await Promise.all([
    fetchWeather(settings),
    fetchCalendar(settings, importedCalendar),
  ]);

  if (version !== renderVersion) return;
  const { events, source = "", error = "" } = withRoomEvents(calendar);
  calendarError = error;
  calendarSource = source;
  document.getElementById("calendarSource").textContent = source;

  if (weatherJson?.list?.[0]) {
    els.weatherRow.classList.remove("hidden");
    els.weatherTemp.textContent = `${Math.round(weatherJson.list[0].main.temp)}°C now`;
  }
  const rainSlot = willRainToday(weatherJson);
  plannerContext = { events, calendarReady: hasCalendar && !calendarError, rain: rainSlot ? new Date(rainSlot.dt * 1000) : null };
  if (planOpened) renderDayPlan();
  if (rainSlot) els.weatherNote.textContent = `Rain near ${formatTime(new Date(rainSlot.dt * 1000))}`;

  const todayEmptyMsg = hasCalendar ? (calendarError || "Nothing on the calendar right now.") : "Nothing on the calendar right now.";
  const calendarEmptyMsg = hasCalendar
    ? (calendarError || "No upcoming events found.")
    : "Add a calendar link or import an .ics file in Settings.";
  renderTimeline(els.timeline, events, todayEmptyMsg, !!calendarError);
  renderTimeline(els.calendarList, events, calendarEmptyMsg, !!calendarError);

  const [stocks, news] = await extraSources;
  if (version !== renderVersion) return;
  syncStockTrackers(stocks);
  if (stocks.length) renderLife();
  renderNews(settings, news);
  const portfolio = portfolioSummary(holdings, stocks);
  renderPortfolio(portfolio, Boolean(settings.stocksApiKey));
  const briefingText = buildBriefing(events, rainSlot, weatherJson, stocks, news, portfolio)
    || "Add a calendar or weather source in Settings to get a briefing.";
  els.briefText.textContent = briefingText;


  els.speakBtn.onclick = () => speak(buildSpokenReport([briefingText, schoolReport()].filter(Boolean).join(" "), getTasks()), settings);
  if (announce && settings.autoSpeak && briefingText) speak(buildSpokenReport([briefingText, schoolReport()].filter(Boolean).join(" "), getTasks()), settings);
}

let plannerContext = { events: [], calendarReady: false, rain: null };
let planOpened = false;
let draftTask = null;
const askForm = document.getElementById("askForm");
const askInput = document.getElementById("askInput");
const askTransit = document.getElementById("askTransit");
const askReply = document.getElementById("askReply");
const speakReply = document.getElementById("speakReply");
const taskDraft = document.getElementById("taskDraft");
const dayPlan = document.getElementById("dayPlan");
const shippingReminder = document.getElementById("shippingReminder");
const morningReminder = document.getElementById("morningReminder");
const morningTimeKey = "benedict_morning_time";
morningReminder.elements.time.value = localStorage.getItem(morningTimeKey) || "08:00";

function savePlannedTask(task) {
  const tasks = getTasks();
  const existing = tasks.find((item) => task.id ? item.id === task.id : task.source && item.source === task.source);
  if (existing) Object.assign(existing, task);
  else tasks.push({ done: false, ...task, id: crypto.randomUUID() });
  setTasks(tasks);
  renderTasks();
  if (planOpened) renderDayPlan();
}

function makeAction(label, action) {
  const button = document.createElement("button");
  button.type = "button";
  button.className = "assistant-button";
  button.textContent = label;
  button.addEventListener("click", action);
  return button;
}

function downloadReminder(title, start, repeat = false, details) {
  const url = URL.createObjectURL(new Blob([reminderCalendar(title, start, repeat, details)], { type: "text/calendar" }));
  const link = document.createElement("a");
  link.href = url;
  link.download = "benedict-reminder.ics";
  link.click();
  setTimeout(() => URL.revokeObjectURL(url), 30_000);
}

function renderDayPlan() {
  const shipments = shippingOrders().filter((item) => item.left <= 86_400_000);
  const suggestions = planDay({ ...plannerContext, tasks: getTasks(), shipments });
  dayPlan.replaceChildren();
  if (!plannerContext.calendarReady || !suggestions.length) {
    const note = document.createElement("p");
    note.textContent = !plannerContext.calendarReady ? "Connect your calendar to see available times." : "No new suggestions for today.";
    dayPlan.append(note);
  }
  for (const { start, reason, ...task } of suggestions) {
    const row = document.createElement("div");
    row.className = "assistant-item";
    const title = document.createElement("strong");
    title.textContent = task.text;
    const time = document.createElement("p");
    time.textContent = start ? `${formatTime(start)} · ${task.minutes} min. ${reason}` : reason;
    row.append(title, time);
    if (start || !task.id) {
      row.append(makeAction(task.id ? "Save time" : "Add task", () =>
        savePlannedTask({ ...task, plannedAt: start?.toISOString() || "" })));
    }
    if (start) row.append(makeAction("Add reminder", () => downloadReminder(task.text, start)));
    dayPlan.append(row);
  }
}

function renderShippingReminder() {
  shippingReminder.replaceChildren();
  const order = shippingOrders().find((item) => item.left <= 86_400_000);
  if (!order) return;
  const title = `Ship Vinted order: ${order.title}`;
  shippingReminder.append(makeAction(title, () => {
    const wait = Math.max(60_000, order.left - 60 * 60_000);
    downloadReminder(title, new Date(Date.now() + wait));
  }));
}

document.getElementById("planDay").addEventListener("click", () => {
  planOpened = true;
  renderDayPlan();
});
function schoolAnswer(query) {
  if (!/\b(school|study|homework|tests?|exams?|assignments?|due)\b/i.test(query)) return null;
  if (/^(remind me|add)\b/i.test(query)) return null;
  const date = new Date();
  const tomorrow = /\btomorrow\b/i.test(query);
  if (tomorrow) date.setDate(date.getDate() + 1);
  const day = localDate(date);
  if (/\bstudy\b/i.test(query)) {
    const target = studyTarget();
    return { message: target ? `Set aside some study time for ${target.title}, ${schoolDate(target.date)}.`
      : "There is no urgent study item in your School tab." };
  }
  if (tomorrow || /\btoday\b/i.test(query)) {
    const items = getSchoolItems().filter((item) => item.date === day);
    return { message: items.length ? items.map((item) => `${schoolTypes[item.type]}: ${item.title}`).join(". ") + "."
      : `No items are recorded in School for ${tomorrow ? "tomorrow" : "today"}.` };
  }
  return { message: schoolReport() || "There are no upcoming items in your School tab." };
}

function transitAnswer(query, settings) {
  if (!/\b(?:bus(?:es)? home|transit home|directions home|get home)\b/i.test(query)) return null;
  if (!settings.homeStop) return { message: "Add the name of a stop near home under Settings, Transit." };
  const url = new URL("https://www.google.com/maps/dir/");
  url.search = new URLSearchParams({ api: "1", destination: settings.homeStop, travelmode: "transit" });
  return { message: `Open Maps for transit directions to ${settings.homeStop} from your current location.`, url };
}

function answerQuestion(readAloud = false) {
  const settings = getSettings();
  const query = askInput.value.trim();
  if (!query) return;
  const reply = transitAnswer(query, settings) || schoolAnswer(query) || askBenedict(query, plannerContext);
  askReply.textContent = reply.message;
  askTransit.classList.toggle("hidden", !reply.url);
  if (reply.url) askTransit.href = reply.url.href;
  else askTransit.removeAttribute("href");
  speakReply.classList.toggle("hidden", !("speechSynthesis" in window));
  if (readAloud) speak(reply.message, settings);
  draftTask = reply.task || null;
  taskDraft.classList.toggle("hidden", !draftTask);
  if (!draftTask) return;
  taskDraft.reset();
  taskDraft.elements.text.value = draftTask.text;
  taskDraft.elements.due.value = draftTask.due;
  taskDraft.elements.text.focus();
}

askForm.addEventListener("submit", (event) => {
  event.preventDefault();
  answerQuestion();
});

const talkButton = document.getElementById("talkToBenedict");
const voiceStatus = document.getElementById("voiceStatus");
const SpeechRecognition = window.SpeechRecognition || window.webkitSpeechRecognition;
let recognition;
talkButton.addEventListener("click", () => {
  if (!SpeechRecognition) {
    voiceStatus.textContent = "This browser does not support in-app voice input. Try the microphone on your keyboard.";
    askInput.focus();
    return;
  }
  if (recognition) {
    recognition.abort();
    voiceStatus.textContent = "";
    return;
  }
  const session = new SpeechRecognition();
  session.lang = "en-US";
  session.interimResults = false;
  session.onresult = (event) => {
    askInput.value = event.results[event.resultIndex][0].transcript;
    voiceStatus.textContent = "";
    answerQuestion(true);
  };
  session.onerror = (event) => {
    if (event.error === "aborted") return;
    voiceStatus.textContent = event.error === "not-allowed" || event.error === "service-not-allowed"
      ? "Enable microphone access for Benedict, or use keyboard dictation."
      : "Voice input did not finish. Try again or use keyboard dictation.";
  };
  session.onend = () => {
    recognition = null;
    talkButton.textContent = "Talk to Benedict";
    if (voiceStatus.textContent === "Listening…") voiceStatus.textContent = "No speech heard. Try again or type.";
  };
  try {
    recognition = session;
    session.start();
    talkButton.textContent = "Stop listening";
    voiceStatus.textContent = "Listening…";
  } catch {
    recognition = null;
    voiceStatus.textContent = "Voice input could not start. Try your keyboard microphone.";
  }
});
speakReply.addEventListener("click", () => speak(askReply.textContent, getSettings()));
taskDraft.addEventListener("submit", (event) => {
  event.preventDefault();
  const data = new FormData(taskDraft);
  const text = data.get("text").trim();
  if (!draftTask || !text) return;
  savePlannedTask({ text, due: data.get("due"), minutes: Number(data.get("minutes")) });
  askReply.textContent = `Saved “${text}”.`;
  draftTask = null;
  taskDraft.classList.add("hidden");
});
morningReminder.addEventListener("submit", (event) => {
  event.preventDefault();
  const time = morningReminder.elements.time.value;
  localStorage.setItem(morningTimeKey, time);
  const [hours, minutes] = time.split(":").map(Number);
  const first = new Date();
  first.setHours(hours, minutes, 0, 0);
  if (+first <= Date.now()) first.setDate(first.getDate() + 1);
  downloadReminder("Benedict morning briefing", first, true, "Open Benedict and tap Plan my day.");
});
const personalReminder = document.getElementById("personalReminder");
personalReminder.addEventListener("submit", (event) => {
  event.preventDefault();
  const status = document.getElementById("personalReminderStatus");
  const [hours, minutes] = personalReminder.elements.time.value.split(":").map(Number);
  const start = new Date();
  start.setHours(hours, minutes, 0, 0);
  const outside = personalReminder.elements.activity.value === "outside";
  if (+start <= Date.now()) {
    if (!outside) {
      status.textContent = "Choose a time later today.";
      return;
    }
    start.setDate(start.getDate() + 1);
  }
  const target = studyTarget();
  downloadReminder(outside ? "Go outside" : "Study time", start, outside,
    !outside && target ? `Work on ${target.title}.` : "Reminder from Benedict.");
  status.textContent = "Open the downloaded calendar reminder and enable its alert.";
});
document.addEventListener("olvenchange", () => {
  renderShippingReminder();
  if (planOpened) renderDayPlan();
});
renderShippingReminder();

const SCHOOL_KEY = "benedict_school";
const schoolTypes = { test: "Test", assignment: "Assignment", homework: "Homework" };
const schoolForm = document.getElementById("schoolForm");
const schoolDateLabel = document.getElementById("schoolDateLabel");
const schoolItems = document.getElementById("schoolItems");
const schoolBriefing = document.getElementById("schoolBriefing");
const saveSchool = document.getElementById("saveSchool");
const cancelSchoolEdit = document.getElementById("cancelSchoolEdit");
const schoolDateFormat = new Intl.DateTimeFormat(undefined, { weekday: "long", month: "short", day: "numeric" });
let schoolEditId = null;

function getSchoolItems() {
  try {
    const items = JSON.parse(localStorage.getItem(SCHOOL_KEY));
    if (Array.isArray(items)) return items.filter((item) => item?.id && Object.hasOwn(schoolTypes, item.type)
      && typeof item.title === "string" && /^\d{4}-\d{2}-\d{2}$/.test(item.date)
      && Number.isFinite(Date.parse(item.date + "T12:00:00")))
      .sort((a, b) => a.date.localeCompare(b.date));
  } catch {}
  return [];
}

function schoolDate(date) {
  return schoolDateFormat.format(new Date(date + "T12:00:00"));
}

function studyTarget(now = new Date()) {
  const today = localDate(now);
  const soon = new Date(now);
  soon.setDate(soon.getDate() + 2);
  return getSchoolItems().find((item) => item.date >= today && item.date <= localDate(soon));
}

function schoolReport(now = new Date()) {
  const today = localDate(now);
  const tomorrow = new Date(now);
  tomorrow.setDate(tomorrow.getDate() + 1);
  const horizon = new Date(now);
  horizon.setDate(horizon.getDate() + 7);
  const upcoming = getSchoolItems().filter((item) =>
    item.date <= localDate(horizon) && (item.type !== "test" || item.date >= today));
  if (!upcoming.length) return "";
  const descriptions = upcoming.slice(0, 4).map((item) => {
    const when = item.date < today ? "overdue" : item.date === today ? "today"
      : item.date === localDate(tomorrow) ? "tomorrow" : schoolDate(item.date);
    return `${schoolTypes[item.type]}: ${item.title}, ${when}`;
  });
  const more = upcoming.length > descriptions.length ? ` See School for ${upcoming.length - descriptions.length} more.` : "";
  return `School. ${descriptions.join(". ")}.${more}`;
}

function renderSchool() {
  const today = localDate();
  const items = getSchoolItems();
  schoolItems.replaceChildren();
  if (!items.length) schoolItems.textContent = "No school items yet.";
  for (const item of items) {
    const row = document.createElement("div");
    row.className = "assistant-item";
    const title = document.createElement("strong");
    title.textContent = `${schoolTypes[item.type]} · ${item.title}`;
    const date = document.createElement("p");
    const past = item.date < today ? (item.type === "test" ? " · Past test" : " · Overdue") : "";
    date.textContent = schoolDate(item.date) + past;
    row.append(title, date,
      makeAction("Edit", () => editSchool(item)),
      makeAction("Mark done", () => {
        writeSchool(getSchoolItems().filter(({ id }) => id !== item.id));
        if (schoolEditId === item.id) resetSchoolForm();
      }));
    schoolItems.append(row);
  }
  schoolBriefing.textContent = schoolReport();
  schoolBriefing.classList.toggle("hidden", !schoolBriefing.textContent);
}

function writeSchool(items) {
  localStorage.setItem(SCHOOL_KEY, JSON.stringify(items));
  renderSchool();
}

function updateSchoolDateLabel() {
  schoolDateLabel.firstChild.textContent = schoolForm.elements.type.value === "test" ? "Test date " : "Due date ";
}

function resetSchoolForm() {
  schoolEditId = null;
  schoolForm.reset();
  updateSchoolDateLabel();
  saveSchool.textContent = "Add item";
  cancelSchoolEdit.classList.add("hidden");
}

function editSchool(item) {
  schoolEditId = item.id;
  schoolForm.elements.type.value = item.type;
  schoolForm.elements.title.value = item.title;
  schoolForm.elements.date.value = item.date;
  updateSchoolDateLabel();
  saveSchool.textContent = "Save changes";
  cancelSchoolEdit.classList.remove("hidden");
  schoolForm.elements.title.focus();
}

schoolForm.elements.type.addEventListener("change", updateSchoolDateLabel);
cancelSchoolEdit.addEventListener("click", resetSchoolForm);
schoolForm.addEventListener("submit", (event) => {
  event.preventDefault();
  const { type, title, date } = Object.fromEntries(new FormData(schoolForm));
  if (!title.trim()) {
    schoolForm.elements.title.focus();
    return;
  }
  const id = schoolEditId || crypto.randomUUID();
  const items = getSchoolItems().filter((item) => item.id !== id);
  writeSchool([...items, { id, type, title: title.trim(), date }]);
  resetSchoolForm();
});
document.addEventListener("visibilitychange", () => {
  if (!document.hidden) {
    renderSchool();
    const settings = getSettings();
    if ((settings.calendarSyncUrl || settings.icsUrl) && Date.now() - lastCalendarCheck > 5 * 60_000) {
      loadAndRender({ announce: false });
    }
  }
});
renderSchool();
loadAndRender({ announce: !(roomPC && location.hash === "#room") });

if (roomPC) {
  import("./room/room.js").then(({ mountRoom }) => mountRoom({
    context: () => plannerContext, tasks: getTasks, school: getSchoolItems,
    report: () => els.briefText.textContent, settings: getSettings,
    saveTask: savePlannedTask, finishTask: task => savePlannedTask({ ...task, done:true }),
    addSchool: item => writeSchool([...getSchoolItems(), { ...item, id: crypto.randomUUID() }]),
    refresh: (data) => {
      roomCalendar = data;
      return loadAndRender({ announce: false });
    }
  })).catch(() => {
    if (location.hash === "#room") els.setupNotice.textContent = "Restart Benedict Room from the downloaded folder.";
  });
}

/* ---------- backup, persistence, updates ---------- */
const BACKUP_KEYS = ["benedict_room_config", "benedict_room_events", STORAGE_KEY, TASKS_KEY, TRACKERS_KEY, SCHOOL_KEY, CALENDAR_FILE_KEY, FILM_CHECKLIST_KEY, morningTimeKey, "benedict_olven_config", "benedict_olven_local"];
navigator.storage?.persist?.(); // ask the browser not to evict our data
const backupNote = document.getElementById("backupNote");
function showBackupNote() {
  const t = localStorage.getItem("benedict_last_backup");
  if (backupNote) backupNote.textContent = t ? "Last backup: " + new Date(t).toLocaleString() : "No backup yet.";
}
showBackupNote();
document.getElementById("exportBtn")?.addEventListener("click", () => {
  const data = {};
  BACKUP_KEYS.forEach((k) => { const v = localStorage.getItem(k); if (v !== null) data[k] = v; });
  const blob = new Blob([JSON.stringify({ app: "benedict", exported: new Date().toISOString(), data })], { type: "application/json" });
  const a = document.createElement("a");
  a.href = URL.createObjectURL(blob);
  a.download = "benedict-backup-" + new Date().toISOString().slice(0, 10) + ".json";
  a.click();
  localStorage.setItem("benedict_last_backup", new Date().toISOString());
  showBackupNote();
});
document.getElementById("importBtn")?.addEventListener("click", () => document.getElementById("importFile").click());
document.getElementById("importFile")?.addEventListener("change", async (e) => {
  try {
    const obj = JSON.parse(await e.target.files[0].text());
    if (obj.app !== "benedict") throw new Error("not a Benedict backup");
    BACKUP_KEYS.forEach((k) => { if (typeof obj.data[k] === "string") localStorage.setItem(k, obj.data[k]); });
    location.reload();
  } catch (err) {
    if (backupNote) backupNote.textContent = "Import failed: " + err.message;
  }
});

if ("serviceWorker" in navigator) {
  const serviceWorker = navigator.serviceWorker;
  let controller = serviceWorker.controller;
  const notice = document.getElementById("updateNotice");
  document.getElementById("refreshApp").addEventListener("click", () => location.reload());
  serviceWorker.addEventListener("controllerchange", () => {
    if (controller && serviceWorker.controller !== controller) notice.classList.remove("hidden");
    controller = serviceWorker.controller;
  });

  window.addEventListener("load", async () => {
    try {
      const registration = await serviceWorker.register("./service-worker.js", { updateViaCache: "none" });
      const check = () => registration.update().catch(() => {});
      check();
      document.addEventListener("visibilitychange", () => { if (!document.hidden) check(); });
      window.addEventListener("online", check);
    } catch (error) {
      console.error(error);
    }
  });
}

initFilmChecklist();
