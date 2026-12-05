import ICAL from "./vendor/ical.min.js";

export function parseICS(raw, now = new Date()) {
  const calendar = new ICAL.Component(ICAL.parse(raw));
  if (calendar.name !== "vcalendar") throw new Error("Expected an iCalendar feed");
  const zones = calendar.getAllSubcomponents("vtimezone");
  for (const zone of zones) ICAL.TimezoneService.register(zone);
  const endOfWindow = new Date(now);
  endOfWindow.setDate(endOfWindow.getDate() + 30);
  const startOfWindow = new Date(now);
  startOfWindow.setDate(startOfWindow.getDate() - 1);

  const events = [];
  const groups = new Map();
  for (const component of calendar.getAllSubcomponents("vevent")) {
    if (!component.hasProperty("dtstart")) continue;
    const event = new ICAL.Event(component);
    const uid = event.uid || Symbol();
    const group = groups.get(uid) || { recurring: [], overrides: [] };
    groups.set(uid, group);
    if (event.isRecurrenceException()) group.overrides.push(event);
    else group.recurring.push(event);
  }

  function add(event, startDate, endDate) {
    if (event.component.getFirstPropertyValue("status") === "CANCELLED") return;
    const start = startDate.toJSDate();
    const end = endDate.toJSDate();
    if (start >= endOfWindow || (end < startOfWindow && start < startOfWindow)) return;
    events.push({ title: event.summary, location: event.location, allDay: startDate.isDate, start, end });
  }

  try {
    for (const group of groups.values()) {
      if (!group.recurring.length) {
        for (const event of group.overrides) add(event, event.startDate, event.endDate);
      }
      for (const event of group.recurring) {
        if (!event.isRecurring()) {
          add(event, event.startDate, event.endDate);
          continue;
        }
        for (const override of group.overrides) event.relateException(override);
        const iterator = event.iterator();
        let occurrence;
        // Bound expansion for malformed or unusually dense feeds.
        for (let count = 0; count < 50_000 && (occurrence = iterator.next()); count++) {
          if (occurrence.toJSDate() >= endOfWindow) break;
          const detail = event.getOccurrenceDetails(occurrence);
          add(detail.item, detail.startDate, detail.endDate);
        }
      }
    }
  } finally {
    for (const zone of zones) ICAL.TimezoneService.remove(zone.getFirstPropertyValue("tzid"));
  }

  return events.sort((a, b) => a.start - b.start);
}
