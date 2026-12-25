import { homeControls } from "./home-controls.js";

const KEY = "benedict_home_connection";
const byId = (id) => document.getElementById(id);
let connection;
let lastPublished;
let timer;
let busy;
let queued = false;
const validEndpoint = (url) => /^https:\/\/script\.google\.com\/macros\/s\/[\w-]+\/exec$/.test(url);

async function call(action, body, target = connection) {
  const resp = await fetch(target.url, {
    method: "POST", credentials: "omit", redirect: "follow", referrerPolicy: "no-referrer",
    headers: { "Content-Type": "text/plain;charset=UTF-8" },
    body: JSON.stringify({ action, key: target.key, ...body }),
    signal: AbortSignal.timeout(20000),
  });
  const result = await resp.json();
  if (!resp.ok || !result.ok) throw new Error(result.error || "Sync unavailable");
  return result;
}

function renderLinks(links = []) {
  const inbox = byId("homeInbox");
  inbox.replaceChildren();
  byId("homeLinks").classList.toggle("hidden", !links.length);
  for (const link of links) {
    if (typeof link.url !== "string" || !link.url.startsWith("https://")) continue;
    const anchor = document.createElement("a");
    anchor.textContent = link.title;
    anchor.href = link.url;
    anchor.target = "_blank";
    anchor.rel = "noopener noreferrer";
    const row = document.createElement("li");
    row.append(anchor);
    inbox.append(row);
  }
}

export function applyVoiceChanges(items, changes, list) {
  const index = new Map(items.map(item => [item.id, item]));
  for (const change of changes) {
    if (!change || change.list !== list || !change.item?.id) continue;
    const id = change.item.id;
    if (change.done) {
      if (list === "school") index.delete(id);
      else if (index.has(id)) index.set(id, { ...index.get(id), done: true });
    } else if (!index.has(id)) index.set(id, change.item);
  }
  return [...index.values()];
}

export function initHomeSync({ getSchool, getTasks, saveSchool, saveTasks }) {
  const status = byId("homeSyncStatus");
  const controls = homeControls(byId("homeControls"), async settings => {
    const target = connection;
    if (!target) throw new Error("Connect to your Home bridge first.");
    const result = await call("configure", { settings }, target);
    if (connection !== target) throw new Error("The connection changed. Please try again.");
    return result;
  });
  try { connection = JSON.parse(localStorage.getItem(KEY)); } catch {}
  if (connection) {
    byId("homeUrl").value = connection.url;
    byId("homeKey").value = connection.key;
  }

  function snapshot() {
    return {
      school: getSchool().map(({ id, type, title, date, notes }) =>
        ({ id, type, title, date, notes: String(notes || "").slice(0, 20000) })),
      tasks: getTasks().map(({ id, text, due, done }) => ({ id, text, due, done })),
    };
  }

  async function sync() {
    if (busy) { queued = true; return; }
    if (!connection) return;
    busy = true;
    const target = connection;
    try {
      const current = await call("pull", {}, target);
      if (connection !== target) return;
      const changes = Array.isArray(current.pending) ? current.pending : [];
      if (changes.length) {
        saveSchool(applyVoiceChanges(getSchool(), changes, "school"));
        saveTasks(applyVoiceChanges(getTasks(), changes, "tasks"));
      }
      const lists = snapshot();
      const serialized = JSON.stringify(lists);
      let result = current;
      if (lastPublished !== serialized || changes.length) {
        const updated = await call("publish", { ...lists, revision: current.revision, ack: changes.map(change => change.id) }, target);
        if (connection !== target) return;
        result = { ...current, ...updated };
        lastPublished = serialized;
      } else if (current.protocol < 2 || !current.protocol) {
        const inbox = await call("inbox", {}, target);
        if (connection !== target) return;
        result = { ...current, ...inbox };
      }
      renderLinks(result.links);
      controls(result);
      status.textContent = `Last synced at ${new Date().toLocaleTimeString()}`;
    } catch (error) {
      if (connection === target) status.textContent = error instanceof SyntaxError
        ? "The bridge did not respond. Check its URL and deployment access."
        : `Sync failed. ${error.message}`;
    } finally {
      busy = false;
      if (queued) { queued = false; schedule(); }
    }
  }

  function schedule() {
    clearTimeout(timer);
    timer = setTimeout(sync, 450);
  }

  byId("homeConnect").addEventListener("click", async () => {
    const url = byId("homeUrl").value.trim();
    const key = byId("homeKey").value.trim();
    if (!validEndpoint(url) || !/^[a-f0-9]{64}$/i.test(key)) {
      status.textContent = "Enter the Apps Script deployment URL and its 64-character Home key.";
      return;
    }
    const target = { url, key };
    const button = byId("homeConnect");
    button.disabled = true;
    byId("homeDisconnect").disabled = true;
    try {
      await call("pull", {}, target);
      localStorage.setItem(KEY, JSON.stringify(target));
      connection = target;
      lastPublished = undefined;
      schedule();
    } catch {
      status.textContent = "Could not connect. Check the Home key and web app access.";
    } finally {
      button.disabled = false;
      byId("homeDisconnect").disabled = false;
    }
  });
  byId("homeDisconnect").addEventListener("click", () => {
    localStorage.removeItem(KEY);
    connection = undefined;
    byId("homeKey").value = "";
    byId("homeUrl").value = "";
    status.textContent = "Disconnected on this phone.";
    renderLinks();
    controls(null);
  });
  window.addEventListener("online", schedule);
  window.addEventListener("storage", (e) => {
    if (["benedict_tasks", "benedict_school"].includes(e.key)) schedule();
    if (e.key === KEY) location.reload();
  });
  document.addEventListener("visibilitychange", () => { if (!document.hidden) schedule(); });
  setInterval(() => { if (!document.hidden && connection) schedule(); }, 60000);
  schedule();
  return schedule;
}

export async function readStudyPdf(file) {
  if (file.size > 10 * 1024 * 1024) throw new Error("Choose a PDF under 10 MB.");
  const base = "https://cdn.jsdelivr.net/npm/pdfjs-dist@5.4.624/build/";
  const pdfjs = await import(base + "pdf.min.mjs");
  pdfjs.GlobalWorkerOptions.workerSrc = base + "pdf.worker.min.mjs";
  const loading = pdfjs.getDocument({ data: await file.arrayBuffer(), isEvalSupported: false });
  try {
    const pdf = await loading.promise;
    const pages = [];
    let length = 0;
    for (let index = 1; index <= Math.min(pdf.numPages, 30) && length < 20000; index++) {
      const page = await pdf.getPage(index);
      const text = (await page.getTextContent()).items.map(item => (item.str || "") + (item.hasEOL ? "\n" : " ")).join("");
      pages.push(text);
      length += text.length;
    }
    const extracted = pages.join("\n\n").trim().slice(0, 20000);
    if (!extracted) throw new Error("This PDF has no selectable text. Paste your notes instead.");
    return extracted;
  } finally { await loading.destroy(); }
}
