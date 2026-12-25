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

export function initHomeSync(getSchool, getTasks) {
  const status = byId("homeSyncStatus");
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
      const lists = snapshot();
      const serialized = JSON.stringify(lists);
      let result;
      if (lastPublished !== serialized) {
        const { revision } = await call("pull", {}, target);
        if (connection !== target) return;
        result = await call("publish", { ...lists, revision }, target);
        if (connection !== target) return;
        lastPublished = serialized;
      } else {
        result = await call("inbox", {}, target);
      }
      if (connection !== target) return;
      renderLinks(result.links);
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
