const minute = 60_000;
const visit = /(?:^|[^\p{L}])(?:grand\s?parents?|grandma|grandpa|grandmother|grandfather|trip|flight|airport|weekend away|babičk\p{L}*|dědečk\p{L}*)(?=$|[^\p{L}])/iu;

export function localDate(date = new Date()) {
  const part = (n) => String(n).padStart(2, "0");
  return `${date.getFullYear()}-${part(date.getMonth() + 1)}-${part(date.getDate())}`;
}

export function atHour(date, hour) {
  const result = new Date(date);
  result.setHours(hour, 0, 0, 0);
  return result;
}

export function freeSlot(events, earliest, latest, minutes) {
  let start = +earliest;
  const duration = minutes * minute;
  for (const event of [...events].sort((a, b) => a.start - b.start)) {
    const end = +(event.end > event.start ? event.end : new Date(+event.start + 60 * minute));
    if (end <= start) continue;
    if (+event.start >= start + duration) break;
    start = end;
  }
  return start + duration <= +latest ? new Date(start) : null;
}

export function planDay({ events, tasks, calendarReady, shipments = [], rain, now = new Date() }) {
  const dailyEnd = atHour(now, 21);
  const day = localDate(now);
  const planned = tasks.filter((task) => !task.done && task.plannedAt).map((task) => {
    const start = new Date(task.plannedAt);
    return { start, end: new Date(+start + (Number(task.minutes) || 25) * minute) };
  });
  const busy = [...events, ...planned];
  const suggestions = [];

  function suggest(task, reason, latest = dailyEnd, earliest = now) {
    const start = calendarReady ? freeSlot(busy, earliest, latest, task.minutes) : null;
    if (start) busy.push({ start, end: new Date(+start + task.minutes * minute) });
    suggestions.push({ ...task, start, reason });
  }

  for (const event of events) {
    if (event.start <= now || localDate(event.start) !== day || !visit.test(event.title || "")) continue;
    const source = `pack:${event.start.toISOString()}:${event.title}`;
    if (tasks.some((task) => task.source === source)) continue;
    const morningEnd = new Date(Math.min(+atHour(now, 12), +event.start));
    const earliest = new Date(Math.max(+now, +atHour(now, 7)));
    const task = { text: `Pack for ${event.title}`, source, due: day, minutes: 20 };
    const latest = freeSlot(busy, earliest, morningEnd, task.minutes) ? morningEnd : event.start;
    suggest(task, "Get ready before the visit or trip.", latest, earliest);
    break;
  }

  for (const shipment of shipments.slice(0, 1)) {
    const source = `ship:${shipment.id}`;
    if (tasks.some((task) => task.source === source)) continue;
    suggest({ text: `Pack Vinted order: ${shipment.title}`, source, due: day, minutes: 15 },
      "Olven shows this order is due to ship soon.");
  }

  const pending = tasks.filter((task) => !task.done && (!task.due || task.due <= day));
  pending.sort((a, b) => (a.due || "9999").localeCompare(b.due || "9999"));
  for (const task of pending.filter((task) => !(task.plannedAt && new Date(task.plannedAt) >= now)).slice(0, 3 - suggestions.length)) {
    const outdoor = /\b(walk|bike|mow|garden|hike)\b/i.test(task.text);
    const minutes = Number(task.minutes) || 25;
    const beforeRain = outdoor && rain > now && rain < dailyEnd && calendarReady
      && freeSlot(busy, now, rain, minutes);
    suggest({ ...task, minutes }, beforeRain ? "Fit it in before the forecast rain."
      : task.due ? "This task is due today or overdue." : "This task is still open.", beforeRain ? rain : dailyEnd);
  }
  return suggestions;
}

export function askBenedict(input, { events, calendarReady, now = new Date() }) {
  const query = input.trim();
  if (/^(what(['’]s| is) (next|on my calendar)|next event)\b/i.test(query)) {
    const next = events.find((event) => event.start > now);
    return { message: next ? `${next.title || "Event"} at ${next.start.toLocaleString()}`
      : calendarReady ? "You have no upcoming events in the loaded calendar." : "I need a working calendar connection to check." };
  }

  if (/\b(free slot|free time|am i free|find.*time)\b/i.test(query)) {
    const minutes = Number(query.match(/\b(\d{1,3})\s*(?:min\b|minutes?\b)/i)?.[1]) || 30;
    const tomorrow = /\btomorrow\b/i.test(query);
    const date = new Date(now);
    if (tomorrow) date.setDate(date.getDate() + 1);
    const start = calendarReady ? freeSlot(events, tomorrow ? atHour(date, 8) : now, atHour(date, 21), minutes) : null;
    return { message: !calendarReady ? "I need a working calendar connection to find a free slot."
      : start ? `Your calendar has ${minutes} minutes free starting ${start.toLocaleString()}.`
      : "I couldn't find a gap that long before 9 PM." };
  }

  const request = query.match(/^(?:remind me to |add (?:a )?task[: ]+)(.+)$/i);
  if (request) {
    const date = new Date(now);
    const day = request[1].match(/\b(today|tomorrow)\b/i)?.[1]?.toLowerCase();
    if (day === "tomorrow") date.setDate(date.getDate() + 1);
    const text = request[1].replace(/\s+(?:today|tomorrow)\s*$/i, "").trim();
    return { message: "Review the task below, then save it.", task: { text, due: day ? localDate(date) : "" } };
  }
  return { message: 'Try “What’s next?”, “Find 30 minutes free tomorrow”, or “Remind me to pack tomorrow”.' };
}

export function reminderCalendar(title, date, repeat = false, details = "Open Benedict to see your plan.") {
  const escape = (value) => String(value).replace(/\\/g, "\\\\").replace(/\r?\n/g, "\\n").replace(/([,;])/g, "\\$1");
  const stamp = (value) => value.toISOString().replace(/[-:]|\.\d{3}/g, "");
  const time = String(date.getHours()).padStart(2, "0") + String(date.getMinutes()).padStart(2, "0");
  return ["BEGIN:VCALENDAR", "VERSION:2.0", "PRODID:-//Benedict//Reminders//EN", "BEGIN:VEVENT",
    `UID:${crypto.randomUUID()}@benedict`, `DTSTAMP:${stamp(new Date())}`,
    `DTSTART:${localDate(date).replaceAll("-", "")}T${time}00`, "DURATION:PT5M",
    ...(repeat ? ["RRULE:FREQ=DAILY"] : []), `SUMMARY:${escape(title)}`, `DESCRIPTION:${escape(details)}`,
    "BEGIN:VALARM", "TRIGGER:PT0M", "ACTION:DISPLAY", `DESCRIPTION:${escape(title)}`,
    "END:VALARM", "END:VEVENT", "END:VCALENDAR", ""].join("\r\n");
}
