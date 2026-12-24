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
        return homeJson({ ok: true, school: state.school, tasks: state.tasks, revision: state.revision });
      case "inbox":
        return homeJson({ ok: true, links: state.links });
      case "publish":
        if (!Array.isArray(input.school) || !Array.isArray(input.tasks) ||
            input.school.length > 500 || input.tasks.length > 500) return homeJson({ error: "Invalid lists" });
        if (input.revision !== state.revision) return homeJson({ error: "Another session changed the snapshot. Sync again." });
        state.school = input.school;
        state.tasks = input.tasks;
        state.revision++;
        save();
        return homeJson({ ok: true, revision: state.revision, links: state.links });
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
