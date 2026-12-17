import { askBenedict, localDate, planDay } from "../planner.js";
import { RoomAudio } from "./mic.js";
import { appointment, busQuery, busSummary, day, dueAlerts, duration, hear, time } from "./skills.js";

const $ = id => document.getElementById("room" + id);
const configKey = "benedict_room_config";
const eventsKey = "benedict_room_events";
const read = (key, fallback) => {
  try { return JSON.parse(localStorage.getItem(key)) ?? fallback; } catch { return fallback; }
};
const minute = 60000;
const dateFor = date => new Date(date + "T12:00");
const formatList = items => items.slice(0, 4).join(". ") + ".";
const greeting = () => {
  const hour = new Date().getHours();
  return hour < 12 ? "Good morning" : hour < 18 ? "Good afternoon" : "Good evening";
};

async function api(action, data = {}) {
  const response = await fetch("/api/" + action, {
    method:"POST", headers:{"Content-Type":"application/json"}, body:JSON.stringify(data),
    signal: AbortSignal.timeout(action === "chat" ? 55000 : 22000)
  });
  if (!response.ok) throw new Error("Source unavailable");
  return response.json();
}

function entry(parent, when, title, note) {
  const row = document.createElement("div");
  row.className = "room-entry";
  const label = document.createElement("span");
  label.textContent = when;
  const details = document.createElement("div");
  details.textContent = title;
  if (note) {
    const hint = document.createElement("small");
    hint.textContent = note;
    details.append(hint);
  }
  row.append(label, details);
  parent.append(row);
}

function asEvent(data) {
  const convert = value => new Date(value + (data.allDay ? "T00:00" : ""));
  return { ...data, start: convert(data.start), end: convert(data.end) };
}

export async function mountRoom(app) {
  const style = document.createElement("link");
  style.rel = "stylesheet";
  style.href = "./room/room.css";
  document.head.append(style);
  const html = await fetch("./room/room.html");
  if (!html.ok) throw new Error("Room files unavailable");
  const room = document.createElement("dialog");
  room.id = "room";
  room.setAttribute("aria-label", "Benedict Room");
  room.innerHTML = await html.text();
  document.body.append(room);
  const open = document.createElement("button");
  open.className = "assistant-button";
  open.textContent = "Room";
  document.getElementById("settingsBtn").before(open);
  const config = {
    morning:localStorage.getItem("benedict_morning_time") || "07:00", study:"17:00",
    walk:5, city:app.settings().cityName || "Pardubice", alerts:true, commute:false,
    compact:true, pardubice:true, awake:true, display:false, systemVoice:true, ...read(configKey, {})
  };
  const save = () => localStorage.setItem(configKey, JSON.stringify(config));
  const sources = { available:[], failed:[], calendar:[], teams:[], gmail:[], chat:false };
  const localEvents = () => read(eventsKey, []).map(asEvent).filter(e => e.end > new Date());
  const applyCalendar = () => app.refresh({
    google: sources.available.includes("calendar") && !sources.failed.includes("calendar"),
    events:[...sources.calendar, ...localEvents()]
  });
  const school = () => [...app.school(), ...sources.teams].sort((a,b) => a.date.localeCompare(b.date));
  const tasks = () => app.tasks().filter(t => !t.done);
  const events = () => app.context().events.filter(e => e.end > new Date() || e.start > new Date());
  let loading, refreshed = 0;
  let listening = false, auto = false, speaking = false, busy = false, followUntil = 0;
  let ticket = 0, pending, lastBus, routeHome = false, leave, timer, wakeLock;
  let history = [], busOptions = [];
  const music = new Audio();
  let powerSocket, boardTime = 0;
  let tracks = [], trackIndex = 0, musicUrl;
  const voice = new RoomAudio(words => {
    const command = hear(words, Date.now() < followUntil);
    if (command !== null && !busy && !speaking && room.open) run(command);
  }, (on, reason) => {
    listening = on;
    $("Mic").disabled = false;
    $("Mic").setAttribute("aria-pressed", String(on));
    $("Mic").querySelector("span").textContent = on ? "Mute microphone" : "Start listening";
    if (!on) followUntil = 0;
    status();
    if (reason) $("Answer").textContent = reason;
  });

  function status() {
    $("Status").classList.toggle("on", listening);
    const message = (speaking ? "Speaking" : busy ? "Thinking…" : !listening ? "Microphone off"
      : Date.now() < followUntil ? "Listening for a follow-up…" : "Say “Hey Benedict”") +
      (auto ? " · Alerts on" : "");
    if ($("Status").textContent !== message) $("Status").textContent = message;
  }

  function agenda() {
    if (config.compact) return;
    const box = $("Agenda");
    box.replaceChildren();
    const calendar = events().slice(0, 3).map(e => ({
      at:e.start, when:e.allDay ? "All day" : time(e.start), title:e.title, note:day(e.start) + (e.location ? " · " + e.location : "")
    }));
    const due = school().filter(t => t.date >= localDate() || t.type !== "test").slice(0, 3).map(t => ({
      at:dateFor(t.date), when:day(dateFor(t.date)), title:t.title, note:t.type + (t.source ? " · " + t.source : "")
    }));
    const openTasks = tasks().slice(0, 3).map(t => ({
      at:t.plannedAt ? new Date(t.plannedAt) : t.due ? dateFor(t.due) : new Date(8640000000000000),
      when:t.plannedAt ? time(t.plannedAt) : t.due ? day(dateFor(t.due)) : "Task", title:t.text,
      note:t.plannedAt ? day(new Date(t.plannedAt)) : ""
    }));
    for (const row of [...calendar,...due,...openTasks].sort((a,b) => a.at-b.at).slice(0, 4)) {
      entry(box, row.when, row.title, row.note);
    }
    if (!box.childNodes.length) box.textContent = "No upcoming items loaded. Open the app to add your school work or connect a calendar.";
    $("Sources").textContent = [
      sources.failed.length ? "Couldn’t refresh " + sources.failed.join(", ") + "." : "",
      sources.available.includes("gmail") && !sources.failed.includes("gmail") && sources.gmail.length
        ? "Unread mail in Gmail" : ""
    ].filter(Boolean).join(" ");
  }

  function refresh() {
    if (loading) return loading;
    loading = (async () => {
      $("Refresh").disabled = true;
      const result = await api("status");
      sources.chat = result.chat;
      sources.calendarMode = result.calendarMode || "primary";
      if (!$("Options").open) {
        $("AI").hidden = !!result.fixedModel;
        $("Host").value = result.ollama?.host || "";
        $("Model").value = result.ollama?.model || "";
        $("AIStatus").textContent = result.chat ? "Ollama enabled." : "Ollama is off.";
      }
      sources.available = result.sources;
      sources.failed = [];
      sources.gmail = [];
      sources.calendar = [];
      sources.teams = [];
      $("Accounts").textContent = (result.sources.length ? "Signed in to " + result.sources.join(", ") + "."
        : "No optional accounts connected.") + (result.sources.includes("calendar") ? " Calendar access is " + sources.calendarMode + "." : "");
      await Promise.all(result.sources.map(async name => {
        try {
          const values = await api(name);
          sources[name] = name === "calendar" ? values.map(asEvent) : name === "teams" ? values.map(t => ({
            title:t.title, date:localDate(new Date(t.due)), source:"Teams", type:"assignment"
          })) : values;
        } catch { sources.failed.push(name); }
      }));
      await applyCalendar();
      refreshed = Date.now();
      agenda();
    })().catch(() => {
      $("Sources").textContent = "Room service unavailable. Restart Benedict on this PC.";
    }).finally(() => { loading = null; $("Refresh").disabled = false; });
    return loading;
  }

  async function connectAI(data) {
    $("Connect").disabled = $("Disconnect").disabled = true;
    $("AIStatus").textContent = "Checking…";
    try {
      const device = await api("ollama", data);
      history = [];
      sources.chat = !!device;
      $("AIStatus").textContent = device ? "Connected to " + device.model + "." : "Ollama is off.";
      if (!device) $("AI").reset();
    } catch {
      $("AIStatus").textContent = "No change saved. Check the private IPv4 address, installed model and port 11434.";
    } finally { $("Connect").disabled = $("Disconnect").disabled = false; }
  }
  $("AI").onsubmit = e => {
    e.preventDefault();
    connectAI({host:$("Host").value.trim(), model:$("Model").value.trim()});
  };
  $("Disconnect").onclick = () => connectAI({});

  function pickStop(key, label, initial) {
    const form = document.createElement("form");
    const input = document.createElement("input");
    input.placeholder = label + " stop";
    input.setAttribute("aria-label", input.placeholder);
    input.value = config[key]?.label || initial || "";
    input.maxLength = 100;
    input.minLength = 2;
    input.required = true;
    const search = document.createElement("button");
    search.textContent = "Find " + label.toLowerCase();
    const results = document.createElement("div");
    form.append(input, search);
    $("Pickers").append(form, results);
    form.onsubmit = async event => {
      event.preventDefault();
      results.textContent = "Looking up stops…";
      search.disabled = true;
      try {
        const choices = await api("stops", {name:input.value.trim(), pardubice:key === "board" || config.pardubice});
        results.textContent = choices.length ? "" : "Try adding a town or a different spelling.";
        if (!choices.length) return;
        const select = document.createElement("select");
        select.setAttribute("aria-label", label + " results");
        select.add(new Option("Choose a stop…", ""));
        choices.forEach((value,i) => select.add(new Option(value.label, i)));
        select.onchange = () => {
          if (!select.value) return;
          config[key] = choices[select.value];
          input.value = config[key].label;
          save();
          $("BoardPanel").hidden = true;
          lastBus = leave = null;
          busOptions = [];
          drawBuses();
          results.textContent = "Saved.";
        };
        results.append(select);
        select.focus();
      } catch { results.textContent = "Stop search is unavailable. Try again later."; }
      finally { search.disabled = false; }
    };
  }
  pickStop("board", "Departures", "Hlavní nádraží");
  pickStop("home", "Home", app.settings().homeStop);
  pickStop("school", "School");
  function layout() {
    room.classList.toggle("compact", config.compact);
    voice.systemVoice = config.systemVoice;
    if (!config.compact) agenda();
  }
  layout();
  for (const key of ["walk","city","morning","study","commute","alerts","compact","systemVoice","awake","display","pardubice"]) {
    const element = $(key[0].toUpperCase()+key.slice(1));
    const checkbox = element.type === "checkbox";
    element[checkbox ? "checked" : "value"] = config[key];
    element.onchange = () => {
      config[key] = checkbox ? element.checked : key === "walk" ? Math.min(90, Math.max(0, Math.round(+element.value))) : element.value;
      if (key === "walk") {
        element.value = config.walk;
        busOptions = [];
        drawBuses();
      }
      if (["walk","commute"].includes(key)) leave = null;
      if (key === "compact" || key === "systemVoice") layout();
      if (key === "awake") preventSleep();
      if (key === "display") keepAwake();
      save();
    };
  }

  async function departures() {
    const name = config.board?.label || "Pardubice, Hlavní nádraží";
    $("Station").textContent = name;
    $("BoardList").replaceChildren();
    $("BoardPanel").hidden = false;
    boardTime = 0;
    $("Journey").classList.remove("show");
    lastBus = null;
    try {
      const rows = await api("departures", {stop:config.board?.id || ""});
      if (!rows.length) return "No upcoming DPMP departures found at " + name + ". Try reselecting the stop.";
      const stamp = new Intl.DateTimeFormat("en-GB",{hour:"2-digit", minute:"2-digit", timeZone:"Europe/Prague"});
      const date = new Intl.DateTimeFormat("en-GB",{day:"numeric",month:"short",timeZone:"Europe/Prague"});
      const format = row => {
        const when = new Date(row.time);
        return (date.format(when) === date.format(new Date()) ? "" : date.format(when) + " ") + stamp.format(when);
      };
      for (const row of rows) {
        entry($("BoardList"), format(row), row.line + " · " + row.to, row.live ? "Live estimate" : "Scheduled");
      }
      boardTime = Date.now();
      return "From " + name + ". " + rows.slice(0,3).map(row =>
        "Line " + row.line + " to " + row.to + (row.live ? ", estimated at " : ", scheduled at ") + format(row)
      ).join(". ") + ".";
    } catch { return "I couldn't check Pardubice departures. Try again or use the DPMP link."; }
  }

  function drawBuses() {
    $("Journey").classList.toggle("show", busOptions.length > 0);
    const [from,to] = routeHome ? [config.school, config.home] : [config.home,config.school];
    $("Switch").textContent = (routeHome ? "To home" : "To school") + " ⇄";
    $("Route").textContent = from && to ? from.name + " → " + to.name : "Save two stops for departures in either direction.";
    const box = $("Buses");
    box.replaceChildren();
    for (const route of busOptions.slice(0, 3)) {
      const first = route.legs[0];
      const start = new Date(first.time);
      const when = (day(start) === "today" ? "" : day(start) + " ") + time(start);
      entry(box, when, route.legs.map(l => l.line).join(" → ") + " · " + (first.headsign || first.to),
        (first.live ? "Live estimate" : "Scheduled") + " · Leave " + time(Date.parse(route.start) - config.walk * minute)
        + " · Arrive " + time(route.arrival));
    }
  }

  async function buses(request, arm = false) {
    if (!config.home || !config.school) {
      action("Set stops", setup);
      return "Choose your home and school stops in Room settings first.";
    }
    routeHome = request.home;
    const [from,to] = routeHome ? [config.school, config.home] : [config.home,config.school];
    const start = new Date();
    if (request.tomorrow) {
      start.setDate(start.getDate()+1);
      const [hour,min] = (config.morning || "07:00").split(":").map(Number);
      start.setHours(hour,min,0,0);
    }
    let after = +start + config.walk * minute;
    if (request.skip && lastBus) after = Math.max(after, lastBus.depart + 1000);
    busOptions = request.skip ? busOptions.filter(b => Date.parse(b.start) >= after) : [];
    drawBuses();
    if (!busOptions.length) {
      try {
        busOptions = await api("buses", {from:from.id, to:to.id, after});
      } catch {
        return "I couldn't check the bus service just now. Try again, or reselect the stops if the route has changed.";
      }
    }
    drawBuses();
    if (!busOptions.length) return "I couldn't find a bus between those stops. Check the route and local coverage.";
    const first = busOptions[0];
    lastBus = {home:request.home, tomorrow:request.tomorrow, depart:Date.parse(first.legs[0].time), at:Date.now()};
    if (arm && !request.tomorrow && !request.home) {
      const target = new Date(Date.parse(first.start) - config.walk * minute);
      if (target - Date.now() < 3 * 60 * minute) leave = target;
    }
    return busSummary(first, config.walk);
  }

  function action(label, callback) {
    const button = document.createElement("button");
    button.textContent = label;
    button.onclick = callback;
    $("Actions").append(button);
  }

  function link(label, url) {
    const anchor = document.createElement("a");
    anchor.href = url;
    anchor.textContent = label;
    anchor.target = "_blank";
    anchor.rel = "noreferrer";
    $("Actions").append(anchor);
  }

  function draft(prompt, commit) {
    pending = {commit, expires: Date.now() + 45000};
    action("Confirm", () => run("confirm"));
    action("Cancel", () => run("cancel"));
    return prompt + " Say confirm or cancel.";
  }

  function stopMusic() {
    music.pause();
    music.removeAttribute("src");
    music.load();
    if (musicUrl) URL.revokeObjectURL(musicUrl);
    musicUrl = null;
    $("Now").hidden = true;
  }

  async function play(index) {
    stopMusic();
    trackIndex = index % (tracks.length || 1);
    const file = tracks[trackIndex];
    const title = file ? file.name : "SomaFM · Groove Salad";
    music.src = file ? (musicUrl = URL.createObjectURL(file)) : "https://ice2.somafm.com/groovesalad-128-mp3";
    try {
      await music.play();
      $("Now").hidden = false;
      $("Now").querySelector("span").textContent = title;
      return "Playing " + title + ".";
    } catch { return "I couldn't play that. Select an audio file in Room settings or check the connection."; }
  }
  music.onended = () => { if (tracks.length > 1) play(trackIndex + 1); else stopMusic(); };
  $("Files").onchange = e => { stopMusic(); tracks = [...e.target.files]; };
  $("Now").querySelector("button").onclick = stopMusic;

  function timerDisplay() {
    $("Timer").hidden = !timer;
    if (!timer) return;
    const seconds = Math.max(0, Math.ceil((timer - Date.now()) / 1000));
    $("Timer").querySelector("span").textContent = "Timer · " + Math.floor(seconds/60) + ":" + String(seconds % 60).padStart(2,"0");
  }
  $("Timer").querySelector("button").onclick = () => { timer = null; timerDisplay(); };

  function schoolSummary(filter = "") {
    const items = school().filter(t => filter ? day(dateFor(t.date)) === filter : t.date >= localDate() || t.type !== "test");
    const text = items.map(t => (t.source || t.type) + ". " + t.title + ", " + day(dateFor(t.date)));
    return (text.length ? formatList(text) : "No matching school items loaded.") +
      (sources.failed.includes("teams") ? " I couldn't refresh Teams." : "");
  }

  async function briefing() {
    if (loading || Date.now() - refreshed > 5 * minute) await refresh();
    const parts = ["Hello. " + greeting() + "."];
    if (config.commute && [1,2,3,4,5].includes(new Date().getDay()) && new Date().getHours() < 12) {
      parts.push(await buses({home:false}, auto));
    }
    const upcoming = events().find(e => e.start > new Date());
    const report = app.report().replace("Next up: ", upcoming ? "Next up " + day(upcoming.start) + ". " : "Next up. ");
    if (!/^(Loading|Add a calendar)/.test(report)) parts.push(report);
    if (school().length || sources.failed.includes("teams")) parts.push(schoolSummary());
    const plan = planDay({...app.context(), tasks:tasks()});
    const packing = plan.find(p => p.source?.startsWith("pack:"));
    if (packing) parts.push(packing.text + (packing.start ? " at " + time(packing.start) : "") + ".");
    if (tasks().length) parts.push("Open tasks. " + formatList(tasks().map(t => t.text)));
    if (sources.gmail.length) parts.push("You have unread email.");
    if (sources.failed.includes("calendar")) parts.push("Google Calendar didn't refresh.");
    if (parts.length === 1) parts.push("No items loaded yet. Open the app to add your calendar or school work.");
    return parts.join(" ");
  }

  async function answer(query) {
    const q = query.toLowerCase();
    const proposal = pending;
    pending = null;
    if (/^(confirm|yes|save|yes please|do it|go ahead|cancel|no|never mind)$/.test(q)) {
      if (!proposal || Date.now() > proposal.expires) return "There’s nothing waiting for confirmation.";
      return /^(cancel|no|never mind)$/.test(q) ? "Cancelled." : proposal.commit();
    }
    if (!q || /^(hi|hello|hey)$/.test(q)) return "Hello. How can I help?";
    if (/^(mute|stop listening|mute microphone)$/.test(q)) {
      voice.mute();
      return "Microphone off.";
    }
    if (/\b(briefing|brief me|good morning|start my day)\b/.test(q)) return briefing();
    if (/^(stop|stop music|stop the music|turn off the music)$/.test(q)) {
      stopMusic();
      return "Stopped.";
    }
    if (/^pause/.test(q)) { music.pause(); return "Paused."; }
    if (/^(resume|continue)( the)?( music)?$/.test(q) && music.getAttribute("src")) {
      await music.play();
      return "Resuming.";
    }
    if (/^(next (track|song)|skip)$/.test(q)) return tracks.length ? play(trackIndex+1) : "Choose local music to skip tracks.";
    if (/^play\b/.test(q)) {
      const song = q.replace(/^play (?:some |the )?/, "").replace(/^(?:music|radio|my music)$/, "");
      if (!song) return play(0);
      const index = tracks.findIndex(f => f.name.toLowerCase().includes(song));
      if (index >= 0) return play(index);
      return "I couldn't find that song. Choose files in Room settings or say play music for radio.";
    }
    if (/\btimer\b/.test(q)) {
      if (/cancel|stop|delete/.test(q)) { timer = null; timerDisplay(); return "Timer cancelled."; }
      if (/left|remaining|how long/.test(q)) return timer ? Math.ceil((timer-Date.now())/1000) + " seconds left." : "No timer is running.";
      const seconds = duration(q);
      if (!seconds) return "Try saying set a timer for five minutes.";
      timer = Date.now() + seconds * 1000;
      timerDisplay();
      return "Timer set for " + (seconds % 60 ? seconds + " seconds." : seconds / 60 + " minutes.");
    }
    const finish = query.match(/^(?:mark |complete |finish )(?:the )?(?:task )?(.+?)(?: as done| done| complete)?$/i);
    if (finish) {
      const match = tasks().filter(t => t.text.toLowerCase() === finish[1].toLowerCase());
      if (match.length !== 1) return "Please say the exact name of one open task.";
      return draft("Mark " + match[0].text + " done?", () => {
        app.finishTask(match[0]);
        agenda();
        return "Task completed.";
      });
    }
    const appointmentDraft = appointment(query);
    if (appointmentDraft) {
      if (appointmentDraft.error) return appointmentDraft.error;
      const {title, start, end} = appointmentDraft;
      const when = day(start) + " at " + time(start);
      if (/^remind me/.test(q)) {
        return draft("Remind you to " + title + " " + when + " on this PC?", () => {
          app.saveTask({text:title,due:localDate(start),minutes:15,plannedAt:start.toISOString()});
          agenda();
          return "Reminder saved. Leave Room open with task alerts enabled to hear it.";
        });
      }
      if (loading) await loading;
      const google = sources.available.includes("calendar") && ["primary","shared"].includes(sources.calendarMode);
      const destination = sources.calendarMode === "shared" ? "shared" : "primary";
      const conflict = events().some(e => e.start < end && e.end > start && !e.allDay);
      return draft((conflict ? "That overlaps a calendar event. " : "") + "Add " + title + " " + when +
        " until " + time(end) + (google ? " to your " + destination + " Google Calendar?" : " to this PC’s local calendar?"), async () => {
        if (start <= new Date()) return "That time has passed.";
        if (google) {
          try {
            await api("event", {...appointmentDraft, id:crypto.randomUUID().replaceAll("-","")});
          } catch { return "I couldn't verify the save. Check Google Calendar before trying again."; }
          sources.calendar.push(appointmentDraft);
        } else {
          localStorage.setItem(eventsKey, JSON.stringify([...localEvents(), appointmentDraft]));
        }
        applyCalendar().then(agenda);
        return (google ? "Added to Google Calendar. " : "Saved on this PC. ") + title + ", " + when + ".";
      });
    }
    const schoolDraft = query.match(/^add (?:a |an )?(?:(.+?) )?(test|homework|assignment)(?: (?:for |called )?(.+?))? (?:due |for )?(today|tomorrow)$/i);
    if (schoolDraft) {
      const type = schoolDraft[2].toLowerCase();
      const title = [schoolDraft[1],schoolDraft[3]].filter(Boolean).join(" ") || type;
      const date = new Date();
      if (schoolDraft[4].toLowerCase() === "tomorrow") date.setDate(date.getDate()+1);
      return draft("Save " + title + " as " + type + " for " + day(date) + "?", () => {
        app.addSchool({title,type,date:localDate(date)});
        agenda();
        return "Saved in School.";
      });
    }
    const planner = askBenedict(query, app.context());
    if (planner.task) {
      const task = planner.task;
      if (/\bat\s+/i.test(task.text)) return "For a timed reminder say “Remind me to pack tomorrow at seven A M”.";
      return draft("Save the task " + task.text + (task.due ? " for " + day(dateFor(task.due)) : "") + "?", () => {
        app.saveTask({...task,minutes:25});
        agenda();
        return "Saved in Tasks.";
      });
    }
    if (/^(schedule|put |book |add )/.test(q)) return "Try “Add cinema tomorrow at seven P M” or “Add a maths test tomorrow”.";
    if (/\b(departures?|departure board|trolley ?buses?)\b/.test(q) ||
        (!config.school && /\bnext bus\b/.test(q) && !/\b(home|school)\b/.test(q))) return departures();
    const bus = busQuery(query, lastBus && Date.now() - lastBus.at < 2 * minute ? lastBus : null);
    if (bus) return buses(bus, auto && config.commute);
    lastBus = null;
    if (/\b(time is it|what.s the time|what is the time|current time|tell me the time)\b/.test(q)) return "It's " + time(new Date()) + ".";
    if (/what (day|date)|today.s date/.test(q)) return $("Date").textContent;
    if (/\b(teams|school|study|homework|tests?|exams?|assignments?|due)\b/.test(q)) {
      return schoolSummary(q.match(/\b(today|tomorrow)\b/)?.[0]);
    }
    if (/\b(email|emails|mail|gmail|inbox)\b/.test(q)) {
      if (!sources.available.includes("gmail")) return "Connect Gmail using the Room guide to check unread subject lines.";
      if (sources.failed.includes("gmail")) return "I couldn't refresh Gmail.";
      return sources.gmail.length ? "Latest unread subjects. " + formatList(sources.gmail) : "No unread messages in your inbox.";
    }
    if (/\b(tasks?|to do list)\b/.test(q)) return tasks().length ? formatList(tasks().map(t => t.text)) : "No tasks left.";
    if (/\b(free slot|free time|am i free|find.*time)\b/.test(q) && !/cinema|movie|film/.test(q)) return planner.message;
    if (/\b(calendar|schedule|agenda|what.s next|what is next|what am i doing|next event)\b/.test(q)) {
      const filter = q.match(/\b(today|tomorrow)\b/)?.[0];
      const list = events().filter(e => !filter || day(e.start) === filter);
      if (!list.length) return app.context().calendarReady ? "No matching events in your calendar." : "I have no matching local events. Connect a calendar to see more.";
      return formatList(list.slice(0, q.includes("next") ? 1 : 4).map(e => e.title + ", " + day(e.start) +
        (e.allDay ? ", all day" : " at " + time(e.start))));
    }
    if (/\b(cinema|showtimes|movies|films)\b/.test(q)) {
      const term = query.replace(/^search (?:for )?/i, "") + " showtimes " + config.city;
      link("Open cinema listings", "https://www.google.com/search?q=" + encodeURIComponent(term));
      return "Open the listings here to check showtimes. Then say “Add cinema tonight at seven P M”.";
    }
    const search = query.match(/^(?:(?:web )?search (?:the web )?(?:for )?|look up |who (?:is|was) |what is |tell me about )(.+)$/i);
    if (search && /\b(my|our|me|mine|password|passcode|secret)\b/i.test(search[1])) {
      return "I kept that question private. Try asking about your calendar, tasks, school or email.";
    }
    if (search) {
      link("Search the web", "https://www.google.com/search?q=" + encodeURIComponent(search[1]));
      try {
        const result = await api("lookup",{topic:search[1]});
        if (result.text) {
          link("Wikipedia",result.url);
          return result.text;
        }
      } catch {}
      return "I couldn't find a Wikipedia answer. I've put a web search link on the screen.";
    }
    if (sources.chat) {
      const messages = [...history,{role:"user",content:query}];
      try {
        const text = await api("chat",{messages});
        history = [...messages,{role:"assistant",content:text}].slice(-4);
        return text;
      } catch { return "Local chat isn't responding. Check that Ollama is running and the model is installed."; }
    }
    return "Try “When’s my next bus?”, “Read my briefing”, “What's due tomorrow?” or “Play music”.";
  }

  async function run(query, announcement = false, morningAlerts = null) {
    if (busy || !room.open) return;
    const id = ++ticket;
    busy = true;
    voice.stop();
    voice.pause(true);
    speaking = false;
    music.volume = 0.15;
    status();
    $("Heard").textContent = announcement ? "Benedict" : query || "Hey Benedict";
    $("Actions").replaceChildren();
    $("BoardPanel").hidden = true;
    $("Answer").textContent = "One moment…";
    $("Stop").hidden = false;
    const sound = voice.enableSound().catch(() => {});
    let text;
    try {
      text = announcement ? query : await answer(query.trim().replace(/[.?!]+$/, ""));
      if (morningAlerts) text = morningAlerts + " " + text;
    } catch { text = "I couldn't finish that. Check the connection and try again."; }
    if (id !== ticket) return;
    $("Answer").textContent = boardTime && !$("BoardPanel").hidden ? "Upcoming city departures" : text;
    $("Answer").scrollTop = 0;
    busy = false;
    speaking = true;
    status();
    await sound;
    if (id !== ticket) return;
    try { await voice.say(text); }
    catch {
      if (id === ticket) $("Heard").textContent = "Couldn’t play audio. Check the local service and PC speakers.";
    } finally {
      if (id === ticket) finish(!announcement && morningAlerts === null);
    }
  }

  function finish(follow) {
    speaking = busy = false;
    music.volume = 0.65;
    $("Stop").hidden = true;
    followUntil = follow && listening ? Date.now() + 10000 : 0;
    status();
    const current = ticket;
    setTimeout(() => { if (ticket === current) voice.pause(false); }, 300);
  }

  function silence() {
    ++ticket;
    voice.stop();
    finish(false);
  }

  function setup() { $("Options").showModal(); }
  $("Setup").onclick = $("Stops").onclick = setup;
  $("Close").onclick = () => $("Options").close();
  $("Brief").onclick = () => run("Read my briefing");
  $("Board").onclick = () => run("Pardubice departures");
  $("HideBoard").onclick = () => { $("BoardPanel").hidden = true; };
  $("Ride").onclick = () => run("Bus home");
  $("StudyNow").onclick = () => run("What is due at school?");
  $("Refresh").onclick = refresh;
  $("Switch").onclick = () => {
    routeHome = !routeHome;
    lastBus = null;
    busOptions = [];
    drawBuses();
  };
  $("Departures").onclick = () => run(routeHome ? "Bus home" : "Bus to school");
  $("Stop").onclick = silence;
  $("Mic").onclick = () => {
    if (listening) voice.mute();
    else {
      $("Mic").disabled = true;
      $("Status").textContent = "Starting microphone…";
      voice.listen();
    }
  };
  $("Ask").onsubmit = e => {
    e.preventDefault();
    const input = e.target.querySelector("input");
    if (busy || !input.value.trim()) return;
    run(input.value.trim());
    input.value = "";
  };
  function setAuto(enabled) {
    auto = enabled;
    lastMinute = null;
    if (!auto) leave = null;
    $("Auto").setAttribute("aria-pressed", String(auto));
    $("Auto").textContent = auto ? "Disable spoken alerts" : "Enable spoken alerts";
    status();
  }
  $("Auto").onclick = async () => {
    await voice.enableSound();
    setAuto(!auto);
  };

  let lastMinute, lastAgenda = 0;
  function clock() {
    if (!room.open) return;
    const now = new Date();
    if ($("Clock").textContent !== time(now)) {
      $("Clock").textContent = time(now);
      $("Date").textContent = now.toLocaleDateString("en-GB",{ weekday:"long", day:"numeric", month:"long" });
    }
    if (boardTime && Date.now() - boardTime > minute && !$("BoardPanel").hidden) {
      $("BoardList").textContent = "Times expired. Choose Pardubice departures to refresh.";
      boardTime = 0;
    }
    if (listening && !busy && !speaking) status();
    timerDisplay();
    if (pending && Date.now() > pending.expires) {
      pending = null;
      $("Actions").replaceChildren();
    }
    if (Date.now() - lastAgenda > 15000) {
      lastAgenda = Date.now();
      agenda();
      const available = busOptions.filter(b => Date.parse(b.start) > Date.now());
      if (available.length !== busOptions.length) { busOptions = available; drawBuses(); }
    }
    if (Date.now() - refreshed > 15 * minute && now.getSeconds() === 0) refresh();
    if (busy || speaking) return;
    if (timer && timer <= Date.now()) {
      timer = null;
      timerDisplay();
      run("Time's up.",true);
      return;
    }
    if (!auto || loading || lastMinute === time(now)) return;
    lastMinute = time(now);
    const key = "benedict_room_alerts";
    const sent = read(key, {});
    if (sent.date !== localDate(now)) { sent.date = localDate(now); sent.keys = []; }
    const alerts = dueAlerts(now, config, events(), school(), tasks(), leave)
      .filter(alert => !sent.keys.includes(alert.key));
    if (!alerts.length) return;
    sent.keys.push(...alerts.map(a => a.key));
    localStorage.setItem(key,JSON.stringify(sent));
    const message = alerts.map(a => a.text).filter(Boolean).join(" ");
    if (alerts.some(a => a.type === "morning")) run("Morning briefing",false,message);
    else run(message,true);
  }

  function preventSleep() {
    powerSocket?.close();
    powerSocket = null;
    if (!config.awake || !room.open) {
      $("Power").textContent = "The PC follows its usual sleep settings.";
      return;
    }
    const socket = powerSocket = new WebSocket("ws://" + location.host + "/api/awake");
    $("Power").textContent = "Requesting an idle sleep block…";
    socket.onmessage = ({ data }) => {
      if (socket === powerSocket && JSON.parse(data).active) {
        $("Power").textContent = "Idle sleep block requested successfully. Keep the PC plugged in and lid open.";
      }
    };
    socket.onclose = () => {
      if (socket === powerSocket) $("Power").textContent = "Sleep protection unavailable. Check your PC’s power settings.";
    };
  }
  async function keepAwake() {
    if (!config.display || !room.open) {
      wakeLock?.release();
      return;
    }
    if (!document.hidden && navigator.wakeLock) {
      try { wakeLock = await navigator.wakeLock.request("screen"); } catch {}
    }
  }
  const enter = () => {
    if (room.open) return;
    room.showModal();
    $("Answer").textContent = greeting() + ". What can I help with?";
    $("Heard").textContent = "Try “Hey Benedict, bus departures”";
    $("Actions").replaceChildren();
    $("BoardPanel").hidden = true;
    drawBuses();
    clock();
    refresh();
    preventSleep();
    keepAwake();
  };
  room.onclose = () => {
    silence();
    voice.mute();
    setAuto(false);
    stopMusic();
    pending = timer = lastBus = null;
    history = [];
    preventSleep();
    wakeLock?.release();
    if (location.hash === "#room") window.history.replaceState(null,"",location.pathname);
  };
  window.addEventListener("pagehide", () => { if (room.open) room.close(); });
  document.addEventListener("visibilitychange", keepAwake);
  $("Exit").onclick = () => room.close();
  open.onclick = enter;
  setInterval(clock,1000);
  if (location.hash === "#room") enter();
  else refresh();
}
