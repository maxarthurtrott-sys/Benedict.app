import { localDate } from "../planner.js";

export const time = date => new Date(date).toLocaleTimeString("en-GB", {hour:"2-digit", minute:"2-digit"});
export function day(date, now = new Date()) {
  const tomorrow = new Date(now);
  tomorrow.setDate(tomorrow.getDate() + 1);
  if (localDate(date) === localDate(now)) return "today";
  if (localDate(date) === localDate(tomorrow)) return "tomorrow";
  return date.toLocaleDateString("en-GB", { weekday:"short", day:"numeric", month:"short" });
}

export function hear(words, following) {
  const wake = /^(?:(?:hey|hi|i|a|okay|ok|hello)\s+)?benedict\b[,\s]*/i;
  if (!wake.test(words.trim()) && !following) return null;
  return words.trim().replace(wake, "").replace(/[.?!]+$/, "");
}

const numbers = ("zero one two three four five six seven eight nine ten eleven twelve thirteen fourteen " +
  "fifteen sixteen seventeen eighteen nineteen").split(" ");
function digits(phrase) {
  return phrase.toLowerCase().replace(/\b(twenty|thirty|forty|fifty)(?:[ -](one|two|three|four|five|six|seven|eight|nine))?\b/g,
    (_, tens, unit) => 20 + 10 * ["twenty","thirty","forty","fifty"].indexOf(tens) + (unit ? numbers.indexOf(unit) : 0))
    .replace(/\b[a-z]+\b/g, word => numbers.includes(word) ? numbers.indexOf(word) : word);
}

export function duration(phrase) {
  const match = digits(phrase).match(/\b(\d+|a|an)\s*(seconds?|minutes?|hours?)\b/);
  if (!match) return 0;
  const seconds = (Number(match[1]) || (match[1].startsWith("a") ? 1 : 0)) * ({s:1,m:60,h:3600})[match[2][0]];
  return seconds <= 86400 ? seconds : 0;
}

// A specific day and an unambiguous time are required before offering to write.
export function appointment(phrase, now = new Date()) {
  const match = phrase.match(/^(?:schedule|add|book|put|remind me to)\s+(.+?)\s+(today|tomorrow|tonight)\s+at\s+(.+)$/i);
  if (!match) return null;
  const title = match[1].replace(/^(?:an? )?(?:event )?(?:called )?/i, "").replace(/ (?:in|on|to) my calendar$/i, "").trim();
  const clock = digits(match[3]).replace(/\b([ap])\.? m\.?/g, "$1m").replace(/ (?:in|on|to) my calendar$/, "")
    .match(/^(\d{1,2})(?:[: ](?:oh )?(\d{1,2}))?\s*(am|pm)?$/);
  if (!clock || !title) return { error: "Try “Schedule cinema tomorrow at seven thirty P M”." };
  let hour = Number(clock[1]);
  const minutes = Number(clock[2] || 0);
  const marker = clock[3] || (match[2].toLowerCase() === "tonight" && hour <= 12 ? "pm" : "");
  if (minutes > 59 || hour > 23 || (marker && (hour > 12 || !hour)) ||
      (!marker && hour > 0 && hour <= 12 && !clock[1].startsWith("0") && !match[3].includes(":"))) {
    return { error: "Please include A M or P M, or use a 24-hour time." };
  }
  if (marker) hour = hour % 12 + (marker === "pm" ? 12 : 0);
  const start = new Date(now);
  if (match[2].toLowerCase() === "tomorrow") start.setDate(start.getDate() + 1);
  start.setHours(hour, minutes, 0, 0);
  if (start <= now || start.getHours() !== hour) return { error: "Please choose a valid time in the future." };
  return { title, start, end: new Date(+start + (/cinema|movie|film/i.test(title) ? 120 : 60) * 60000) };
}

export function busSummary(route, walk, now = new Date()) {
  const leave = new Date(Date.parse(route.start) - walk * 60000);
  const first = route.legs[0];
  const next = new Date(first.time);
  const transfers = route.legs.slice(1).map(leg => "Change at " + leg.from + " to the " + leg.line + " at " + time(leg.time) + ".");
  return [
    (first.live ? "Live estimate." : "Scheduled.") + " The " + first.line + " leaves " + first.from +
      " at " + time(next) + (day(next, now) === "today" ? "" : " " + day(next, now)) +
      (first.headsign ? " towards " + first.headsign : "") + ".",
    leave - now < 60000 ? "Leave now." : "Leave at " + time(leave) + ".",
    ...transfers, "Arrive at " + time(route.arrival) + "."
  ].join(" ");
}

export function busQuery(query, last) {
  if (last && /^(?:and |(?:what|with|how) about )?(?:the )?(?:next|later|another|following)(?: one| bus)?$/i.test(query)) {
    return { ...last, skip: true };
  }
  if (last && /^(?:and |what about )?(?:tomorrow|tomorrow morning)$/i.test(query)) {
    return { ...last, tomorrow:true, skip:false };
  }
  if (!/\b(bus(?:es)?|ride home|transit home|get home|get to school|leave for school)\b/i.test(query)) return null;
  return { home:/\b(home|from school)\b/i.test(query) && !/\b(from home|to school)\b/i.test(query),
           tomorrow:/tomorrow/i.test(query), skip:false };
}

export function dueAlerts(now, config, events, school, tasks, leave) {
  const alerts = [];
  const stamp = time(now);
  const today = localDate(now);
  if (config.morning === stamp) alerts.push({key: "morning", type:"morning"});
  if (config.study === stamp) {
    const horizon = new Date(now);
    horizon.setDate(horizon.getDate() + 2);
    const urgent = school.filter(item => item.date >= today && item.date <= localDate(horizon));
    if (urgent.length) alerts.push({key:"study", text:"Time to study for " + urgent[0].title + ", " +
      day(new Date(urgent[0].date + "T12:00"), now) + "."});
  }
  if (leave && leave - now >= 0 && leave - now <= 60000) {
    alerts.push({key:"leave" + leave.toISOString(), text:"It's time to leave for the bus."});
  }
  if (config.alerts && now.getHours() >= 7 && now.getHours() < 22) {
    for (const event of events) {
      const remaining = event.start - now;
      if (!event.allDay && remaining > 9 * 60000 && remaining <= 10 * 60000) {
        alerts.push({key:"event" + event.start.toISOString() + event.title,
          text:event.title + " starts in ten minutes."});
      }
    }
    for (const task of tasks) {
      const start = new Date(task.plannedAt);
      if (!task.done && now >= start && now - start < 60000) {
        alerts.push({key:"task" + task.id + task.plannedAt, text:"Reminder. " + task.text + "."});
      }
    }
  }
  return alerts;
}
