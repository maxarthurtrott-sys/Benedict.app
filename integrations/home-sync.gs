// Use a separate Apps Script project from the calendar bridge.
function createHomeKey() {
  const script = PropertiesService.getScriptProperties();
  if (!script.getProperty("HOME_KEY")) {
    script.setProperty("HOME_KEY", (Utilities.getUuid() + Utilities.getUuid()).replace(/-/g, ""));
  }
}

function homeJson(value) {
  return ContentService.createTextOutput(JSON.stringify(value)).setMimeType(ContentService.MimeType.JSON);
}

const HOME_SWITCHES = ["morning", "studyReminder", "evening", "commute", "briefWeather", "briefNews", "screen", "dim"];
const HOME_TIMES = ["at", "weekendAt", "studyAt", "eveningAt"];
const HOME_STOPS = ["board", "home", "schoolStop"];

function homeSettings(input) {
  const clean = {};
  if (!input || typeof input !== "object" || Array.isArray(input)) return clean;
  for (const key of HOME_SWITCHES) if (typeof input[key] === "boolean") clean[key] = input[key];
  for (const key of HOME_TIMES)
    if (typeof input[key] === "string" && /^(?:[01]\d|2[0-3]):[0-5]\d$/.test(input[key])) clean[key] = input[key];
  if (Number.isFinite(input.speechRate) && input.speechRate >= 0.7 && input.speechRate <= 1.4) clean.speechRate = input.speechRate;
  if (typeof input.voiceName === "string" && input.voiceName.length <= 120) clean.voiceName = input.voiceName;
  if (typeof input.briefTown === "string" && input.briefTown.trim() && input.briefTown.length <= 100) clean.briefTown = input.briefTown.trim();
  if (typeof input.skiUrl === "string" && input.skiUrl.length <= 500 && (!input.skiUrl || /^https:\/\/[\w.-]+\.[a-z]{2,}(?:[/?#][^\s]*)?$/i.test(input.skiUrl)))
    clean.skiUrl = input.skiUrl;
  if (Number.isInteger(input.walk) && input.walk >= 0 && input.walk <= 60) clean.walk = input.walk;
  for (const key of HOME_STOPS) {
    const stop = input[key];
    if (stop && typeof stop.id === "string" && stop.id.length <= 160 &&
        typeof stop.name === "string" && stop.name.length <= 120 &&
        ((!stop.id && !stop.name) || (stop.id.length && stop.name.startsWith("Pardubice,"))))
      clean[key] = { id: stop.id, name: stop.name };
  }
  return clean;
}

function voiceChanges(input) {
  if (!Array.isArray(input) || input.length > 100) return [];
  const clean = [];
  for (const change of input) {
    if (!change || typeof change.id !== "string" || !/^[a-f0-9-]{36}$/i.test(change.id) ||
        !["tasks", "school"].includes(change.list) || !change.item) continue;
    const item = change.item;
    if (typeof item.id !== "string" || !item.id || item.id.length > 120) continue;
    const school = change.list === "school";
    const title = school ? item.title : item.text;
    const date = school ? item.date : item.due;
    if (change.done === true) {
      clean.push({ id: change.id, list: change.list, item: { id: item.id }, done: true });
    } else if (typeof title === "string" && title.trim() && title.length <= 160 &&
        typeof date === "string" && ((!school && !date) || /^\d{4}-\d{2}-\d{2}$/.test(date)) &&
        (!school || ["test", "homework", "assignment"].includes(item.type))) {
      const row = school ? { id: item.id, title, date, type: item.type } : { id: item.id, text: title, due: date };
      clean.push({ id: change.id, list: change.list, item: row });
    }
  }
  return clean;
}

function doPost(event) {
  const props = PropertiesService.getScriptProperties();
  const raw = event?.postData?.contents;
  if (!raw || raw.length > 300000) return homeJson({ error: "Invalid request size" });
  let input;
  try { input = JSON.parse(raw); } catch { return homeJson({ error: "Invalid request" }); }
  const key = props.getProperty("HOME_KEY");
  if (!key || !input || input.key !== key) return homeJson({ error: "Access denied" });

  const lock = LockService.getScriptLock();
  if (!lock.tryLock(5000)) return homeJson({ error: "Sync busy. Try again." });
  try {
    const fileId = props.getProperty("HOME_STATE_FILE");
    const file = fileId ? DriveApp.getFileById(fileId) : null;
    const state = file ? JSON.parse(file.getBlob().getDataAsString("UTF-8")) :
      { school: [], tasks: [], links: [], revision: 0 };
    const now = Date.now();
    state.pending = state.pending || [];
    state.receipts = state.receipts || [];
    state.settings = state.settings || {};
    state.settingsRevision = state.settingsRevision || 0;
    const snapshot = () => ({
      ok: true, protocol: 2, school: state.school, tasks: state.tasks, revision: state.revision,
      links: state.links, pending: state.pending, settings: state.settings,
      settingsRevision: state.settingsRevision, device: state.device || null,
    });
    function applySettings(value) {
      const changes = homeSettings(value);
      if (Object.keys(changes).some(key => JSON.stringify(state.settings[key]) !== JSON.stringify(changes[key]))) {
        Object.assign(state.settings, changes);
        state.settingsRevision++;
      }
    }
    state.links = state.links.filter(link => link.received > now - 7 * 86400000);
    function save() {
      const content = JSON.stringify(state);
      if (file) file.setContent(content);
      else {
        const created = DriveApp.createFile("Benedict Home sync data.json", content, MimeType.PLAIN_TEXT);
        props.setProperty("HOME_STATE_FILE", created.getId());
      }
    }
    switch (input.action) {
      case "pull":
        return homeJson(snapshot());
      case "inbox":
        return homeJson({ ok: true, links: state.links });
      case "publish":
        if (!Array.isArray(input.school) || !Array.isArray(input.tasks) ||
            input.school.length > 500 || input.tasks.length > 500) return homeJson({ error: "Invalid lists" });
        if (input.revision !== state.revision) return homeJson({ error: "Another session changed the snapshot. Sync again." });
        state.school = input.school;
        state.tasks = input.tasks;
        state.revision++;
        if (Array.isArray(input.ack)) {
          const ack = new Set(input.ack);
          state.pending = state.pending.filter(change => !ack.has(change.id));
        }
        save();
        return homeJson(snapshot());
      case "configure":
        applySettings(input.settings);
        save();
        return homeJson(snapshot());
      case "device": {
        const changes = voiceChanges(input.changes);
        const known = new Set([...state.receipts, ...state.pending.map(change => change.id)]);
        const incoming = changes.filter(change => {
          if (known.has(change.id)) return false;
          known.add(change.id);
          return true;
        });
        if (state.pending.length + incoming.length > 500) return homeJson({ error: "Open Benedict on your main phone to finish syncing voice items." });
        if (incoming.length) {
          state.pending.push(...incoming);
          state.receipts = [...state.receipts, ...incoming.map(change => change.id)].slice(-1000);
          state.revision++;
        }
        applySettings(input.settings);
        const voices = Array.isArray(input.voices) ? input.voices.filter(voice => voice &&
          typeof voice.name === "string" && voice.name.length <= 120 &&
          typeof voice.label === "string" && voice.label.length <= 140 && typeof voice.online === "boolean").slice(0, 60) : [];
        state.device = { checked: now, listening: input.listening === true, voiceReady: input.voiceReady === true,
          voices, current: homeSettings(input.current),
          appliedSettingsRevision: Number.isInteger(input.appliedSettingsRevision) ? input.appliedSettingsRevision : 0 };
        save();
        return homeJson({ ...snapshot(), received: changes.map(change => change.id) });
      }
      case "link":
        if (typeof input.url !== "string" || input.url.length > 2048 || !/^https:\/\//.test(input.url) ||
            typeof input.title !== "string" || !input.title.length) return homeJson({ error: "Invalid link" });
        state.links = [{ url: input.url, title: input.title.slice(0, 180), received: now },
          ...state.links.filter(link => link.url !== input.url)].slice(0, 15);
        save();
        return homeJson({ ok: true });
      default:
        return homeJson({ error: "Unknown action" });
    }
  } catch {
    return homeJson({ error: "Sync storage unavailable. Check the Apps Script deployment." });
  } finally { lock.releaseLock(); }
}
