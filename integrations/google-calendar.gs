// Install in a private Google Apps Script project. See the Benedict README.
function createBenedictKey() {
  const properties = PropertiesService.getScriptProperties();
  if (!properties.getProperty("BENEDICT_KEY")) {
    const key = Utilities.getUuid() + Utilities.getUuid();
    properties.setProperty("BENEDICT_KEY", key.replace(/-/g, ""));
  }
}

function doGet(event) {
  const properties = PropertiesService.getScriptProperties();
  const key = properties.getProperty("BENEDICT_KEY");
  const parameters = event && event.parameter;
  if (!key || !parameters || parameters.key !== key) {
    return jsonResponse({ error: "Access denied" });
  }

  const calendarUrl = properties.getProperty("GOOGLE_ICS_URL");
  if (!calendarUrl || !/^https:\/\/calendar\.google\.com\/calendar\/ical\/[^/?#]+\/private-[\w-]+\/basic\.ics$/.test(calendarUrl)) {
    return jsonResponse({ error: "Calendar is not configured" });
  }

  let response;
  try {
    response = UrlFetchApp.fetch(calendarUrl, { muteHttpExceptions: true, followRedirects: false });
  } catch {
    return jsonResponse({ error: "Google Calendar is unavailable" });
  }
  if (response.getResponseCode() !== 200) {
    return jsonResponse({ error: "Google Calendar is unavailable" });
  }
  const ics = response.getContentText();
  if (!ics.trimStart().startsWith("BEGIN:VCALENDAR")) {
    return jsonResponse({ error: "Google did not return an iCalendar feed" });
  }
  return jsonResponse({ ics });
}

function jsonResponse(data) {
  return ContentService.createTextOutput(JSON.stringify(data)).setMimeType(ContentService.MimeType.JSON);
}
