export const FILM_CHECKLIST_KEY = "benedict_film_checklist";
const categories = { chapter: "Film chapters", expedition: "Expeditions" };

function readTasks() {
  const saved = JSON.parse(localStorage.getItem(FILM_CHECKLIST_KEY) || "[]");
  if (!Array.isArray(saved)) throw new Error("Invalid saved checklist");
  return saved;
}

function readImport(hash) {
  // The fragment is read on the device and is never part of the HTTP request.
  const linkData = new URLSearchParams(hash.slice(1)).get("film-checklist");
  if (linkData === null) return null;
  const bytes = Uint8Array.from(atob(linkData), (character) => character.charCodeAt(0));
  const groups = JSON.parse(new TextDecoder("utf-8", { fatal: true }).decode(bytes));
  if (!Array.isArray(groups) || !groups.length) throw new Error("Invalid film checklist");
  return groups.flatMap(([groupId, category, group, entries]) => {
    if (!Number.isInteger(groupId) || !Object.hasOwn(categories, category) ||
        typeof group !== "string" || !group.trim() || !Array.isArray(entries)) {
      throw new Error("Invalid film group");
    }
    return entries.map(([text, done], index) => {
      if (typeof text !== "string" || !text.trim() || (done !== 0 && done !== 1)) {
        throw new Error("Invalid film task");
      }
      return { id: `film-original:${groupId}:${index}`, category, group, text, done: Boolean(done) };
    });
  });
}

function updateTasks(change) {
  const tasks = change(readTasks());
  localStorage.setItem(FILM_CHECKLIST_KEY, JSON.stringify(tasks));
  return tasks;
}

export function initFilmChecklist() {
  const form = document.getElementById("filmTaskForm");
  const list = document.getElementById("filmTasks");
  const status = document.getElementById("filmStatus");
  const progress = document.getElementById("filmProgress");
  const bar = document.getElementById("filmProgressBar");
  const suggestions = document.getElementById("filmGroups");
  let tasks = [];

  function updateProgress() {
    const total = tasks.length;
    const completed = tasks.filter((task) => task.done).length;
    const percent = total ? Math.floor(completed / total * 100) : 0;
    bar.value = percent;
    progress.textContent = `${percent}% · ${completed} of ${total} complete`;
  }

  function updateGroups() {
    const groups = new Set(tasks.filter((task) => task.category === form.elements.category.value)
      .map((task) => task.group));
    suggestions.replaceChildren(...Array.from(groups, (group) => new Option(group)));
  }

  function renderGroup(name, entries) {
    const section = document.createElement("section");
    section.className = "assistant-card film-group";
    const heading = document.createElement("h4");
    heading.textContent = name;
    section.append(heading);
    for (const task of entries) {
      const row = document.createElement("label");
      row.className = "film-task";
      const checkbox = document.createElement("input");
      checkbox.type = "checkbox";
      checkbox.checked = task.done;
      checkbox.addEventListener("change", () => {
        try {
          tasks = updateTasks((current) => current.map((item) =>
            item.id === task.id ? { ...item, done: checkbox.checked } : item));
          status.textContent = "";
          updateProgress();
        } catch {
          checkbox.checked = tasks.find((item) => item.id === task.id)?.done ?? task.done;
          status.textContent = "Could not save your change on this device.";
        }
      });
      const title = document.createElement("span");
      title.textContent = task.text;
      row.append(checkbox, title);
      section.append(row);
    }
    return section;
  }

  function render() {
    updateProgress();
    updateGroups();
    list.replaceChildren();
    if (!tasks.length) {
      list.textContent = "No production tasks yet.";
      return;
    }
    for (const [category, label] of Object.entries(categories)) {
      const groups = new Map();
      for (const task of tasks.filter((item) => item.category === category)) {
        if (!groups.has(task.group)) groups.set(task.group, []);
        groups.get(task.group).push(task);
      }
      if (!groups.size) continue;
      const title = document.createElement("h3");
      title.textContent = label;
      list.append(title);
      for (const [name, entries] of groups) list.append(renderGroup(name, entries));
    }
  }

  form.elements.category.addEventListener("change", updateGroups);
  form.addEventListener("submit", (event) => {
    event.preventDefault();
    const category = form.elements.category.value;
    const group = form.elements.group.value.trim();
    const text = form.elements.title.value.trim();
    if (!group || !text) {
      status.textContent = "Enter a group and a task.";
      return;
    }
    try {
      tasks = updateTasks((current) => [...current, {
        id: crypto.randomUUID(), category, group, text, done: false,
      }]);
      status.textContent = "Task added.";
      form.elements.title.value = "";
      form.elements.title.focus();
      render();
    } catch {
      status.textContent = "Could not save your new task on this device.";
    }
  });

  function importChecklist(hash) {
    const imported = readImport(hash);
    if (!imported) return false;
    tasks = updateTasks((current) => {
      const known = new Set(current.map((task) => task.id));
      return [...current, ...imported.filter((task) => !known.has(task.id))];
    });
    status.textContent = "Checklist loaded. Progress saves on this device.";
    return true;
  }

  const importForm = document.getElementById("filmImportForm");
  importForm.addEventListener("submit", (event) => {
    event.preventDefault();
    try {
      if (!importChecklist(new URL(importForm.elements.checklistLink.value).hash)) {
        throw new Error("Missing checklist");
      }
      importForm.reset();
      render();
    } catch {
      status.textContent = "Could not load the checklist. Check that you copied the whole link.";
    }
  });

  function load() {
    try {
      tasks = readTasks();
      if (importChecklist(location.hash)) {
        document.querySelector('[data-tab="film"]').click();
        history.replaceState(history.state, "", location.pathname + location.search);
      }
    } catch {
      status.textContent = "Could not load the checklist. Try opening the checklist link again.";
    }
    render();
  }

  window.addEventListener("hashchange", load);
  window.addEventListener("storage", (event) => {
    if (event.key === FILM_CHECKLIST_KEY || event.key === null) load();
  });
  load();
}
