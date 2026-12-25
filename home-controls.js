const switches = [
  ["morning", "Read the morning briefing", false],
  ["studyReminder", "Remind me about schoolwork due soon", false],
  ["evening", "Preview tomorrow in the evening", false],
  ["commute", "Include the weekday school bus", false],
  ["briefWeather", "Include weather", true],
  ["briefNews", "Include weekend headlines", true],
  ["screen", "Keep the Xiaomi screen on while charging", true],
  ["dim", "Dim the bedside screen", false],
];
const fields = [
  ["at", "Weekday briefing", "time", "07:00"],
  ["weekendAt", "Weekend briefing", "time", "09:00"],
  ["studyAt", "Study reminder", "time", "17:00"],
  ["eveningAt", "Evening preview", "time", "20:00"],
  ["briefTown", "Town for weather and distance", "text", "Pardubice", 100],
  ["skiUrl", "Official resort conditions URL", "url", "", 500],
  ["walk", "Minutes to walk to a bus stop", "number", 5],
];
const stops = [["board", "Departure stop"], ["home", "Home stop"], ["schoolStop", "School stop"]];

function field(parent, title, element) {
  const label = document.createElement("label");
  label.textContent = title;
  label.append(element);
  parent.append(label);
  return element;
}

function control(tag, name, properties) {
  return Object.assign(document.createElement(tag), { name, ...properties });
}

function choices(select, entries, desired) {
  select.replaceChildren(...entries.map(([value, name]) => new Option(name, value)));
  select.value = desired;
}

function stopPicker(root, key, title, values) {
  const query = field(root, title, control("input", "", { type: "search", placeholder: "Find a Pardubice stop", maxLength: 80 }));
  const search = Object.assign(document.createElement("button"), { type: "button", className: "tracker-btn", textContent: "Find stop" });
  root.append(search);
  const select = field(root, `Choose ${title.toLowerCase()}`, control("select", key));
  const options = new Map();
  function set(stop) {
    options.clear();
    options.set("", "Use default / clear");
    if (stop?.id) options.set(stop.id, stop.name);
    choices(select, [...options], stop?.id || "");
  }
  search.addEventListener("click", async () => {
    const name = query.value.trim();
    if (name.length < 2) { query.focus(); return; }
    search.disabled = true;
    search.textContent = "Searching…";
    try {
      const address = new URL("https://api.transitous.org/api/v1/geocode");
      address.search = new URLSearchParams({ text: `Pardubice, ${name}`, type: "STOP" });
      const response = await fetch(address, { signal: AbortSignal.timeout(10000) });
      if (!response.ok) throw new Error();
      const results = (await response.json()).filter(row => typeof row.id === "string" &&
        row.name?.startsWith("Pardubice,") && row.modes?.includes("BUS"));
      const previous = select.value;
      for (const stop of results) options.set(stop.id, stop.name);
      choices(select, [...options], previous);
      search.textContent = results.length ? "Find another stop" : "No matching stops. Try again";
      if (results.length) select.focus();
    } catch { search.textContent = "Search unavailable. Try again"; }
    finally { search.disabled = false; }
  });
  values[key] = () => ({ id: select.value, name: select.value ? options.get(select.value) : "" });
  return set;
}

export function homeControls(root, configure) {
  const status = root.querySelector("[data-home-device]");
  const panel = root.querySelector("[data-home-fields]");
  const notice = root.querySelector("[data-home-controls-status]");
  const save = root.querySelector("[data-home-save]");
  const values = {};
  const setters = {};
  let baseline = {};
  let dirty = false;
  let saving = false;

  for (const [key, label, initial] of switches) {
    const row = document.createElement("label");
    row.className = "checkbox-row";
    const toggle = control("input", key, { type: "checkbox", checked: initial });
    row.append(toggle, document.createTextNode(label));
    panel.append(row);
    values[key] = () => toggle.checked;
    setters[key] = value => { toggle.checked = value ?? initial; };
  }
  for (const [key, label, type, initial, maxLength] of fields) {
    const input = field(panel, label, control("input", key, { type, value: initial }));
    if (maxLength) input.maxLength = maxLength;
    if (type === "number") Object.assign(input, { min: "0", max: "60", step: "1" });
    values[key] = () => type === "number" ? input.valueAsNumber : input.value.trim();
    setters[key] = value => { input.value = value ?? initial; };
  }
  const speed = field(panel, "Speaking speed", control("select", "speechRate"));
  const rates = [["0.82", "Slower"], ["0.93", "Relaxed"], ["1", "Standard"], ["1.1", "Faster"]];
  values.speechRate = () => Number(speed.value);
  setters.speechRate = value => choices(speed, rates, String((value ?? 0.93).toFixed(2)).replace(/0+$/, "").replace(/\.$/, ""));
  const voice = field(panel, "Speaking voice", control("select", "voiceName"));
  const voiceChoice = "Automatic · installed offline voice";
  voice.title = "An online voice may send reply text to the installed speech provider.";
  values.voiceName = () => voice.value;
  for (const [key, title] of stops) setters[key] = stopPicker(panel, key, title, values);

  function readForm() {
    return Object.fromEntries(Object.entries(values).map(([key, read]) => [key, read()]));
  }

  panel.addEventListener("input", event => { if (event.target.name) dirty = true; });
  panel.addEventListener("change", event => { if (event.target.name) dirty = true; });
  save.addEventListener("click", async () => {
    if (saving) return;
    const updated = readForm();
    const patch = Object.fromEntries(Object.entries(updated).filter(([key, value]) => JSON.stringify(value) !== JSON.stringify(baseline[key])));
    if (!Object.keys(patch).length) { notice.textContent = "No changes to save."; return; }
    if (!updated.briefTown || !Number.isInteger(updated.walk) || updated.walk < 0 || updated.walk > 60 ||
        ["at", "weekendAt", "studyAt", "eveningAt"].some(key => !/^\d\d:\d\d$/.test(updated[key])) ||
        updated.skiUrl && !/^https:\/\/[\w.-]+\.[a-z]{2,}(?:[/?#][^\s]*)?$/i.test(updated.skiUrl)) {
      notice.textContent = "Check your town, walking time, briefing times and the resort URL.";
      return;
    }
    const selected = voice.selectedOptions[0];
    if (patch.voiceName && selected?.dataset.online === "true" &&
        !confirm("Use this online voice? The Android speech provider may receive spoken reply text.")) return;
    saving = true;
    panel.disabled = true;
    save.disabled = true;
    notice.textContent = "Sending settings…";
    try {
      const snapshot = await configure(patch);
      dirty = false;
      saving = false;
      update(snapshot);
      notice.textContent = "Saved. The Xiaomi will pick this up on its next check-in.";
    } catch (error) {
      notice.textContent = error.message || "Could not save settings. Try again.";
    } finally { saving = false; panel.disabled = false; save.disabled = false; }
  });

  function update(snapshot) {
    if (!snapshot) {
      root.hidden = true;
      dirty = false;
      return;
    }
    root.hidden = false;
    const available = snapshot.protocol >= 2;
    panel.disabled = !available || saving;
    save.disabled = !available || saving;
    const device = snapshot.device;
    if (!available) {
      status.textContent = "Update your Home sync Apps Script to enable these controls.";
      return;
    }
    if (!device?.checked) status.textContent = "Waiting for Home Benedict to check in. Open the updated app on the Xiaomi.";
    else {
      const fresh = Date.now() - device.checked < 180000;
      const state = device.listening ? "Listening" : "Microphone idle";
      const speech = device.voiceReady ? "" : " · Speaking voice unavailable";
      status.textContent = `${fresh ? state + speech : "No recent check-in"} · Last seen ${new Date(device.checked).toLocaleString()}`;
    }
    if (dirty || saving) return;
    const settings = { ...snapshot.settings, ...device?.current };
    const pending = device && (snapshot.settingsRevision || 0) > (device.appliedSettingsRevision || 0);
    if (!device || pending) Object.assign(settings, snapshot.settings);
    for (const [key, setter] of Object.entries(setters)) setter(settings[key]);
    const options = Array.isArray(device?.voices) ? device.voices : [];
    choices(voice, [["", voiceChoice], ...options.map(v => [v.name, `${v.label} · ${v.online ? "online" : "offline"}`])], settings.voiceName || "");
    for (const option of voice.options) option.dataset.online = String(options.find(v => v.name === option.value)?.online === true);
    baseline = readForm();
  }
  return update;
}
