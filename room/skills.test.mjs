import test from "node:test";
import assert from "node:assert/strict";
import { appointment, busQuery, busSummary, dueAlerts, duration, hear } from "./skills.js";
import { localDate } from "../planner.js";

const now = new Date(2026, 11, 31, 7, 0, 0);

test("unrelated speech stays idle, wake phrase and short follow-up work", () => {
  assert.equal(hear("what is on my calendar",false), null);
  assert.equal(hear("ask benedict about my day",false), null);
  assert.equal(hear("hey benedict",false), "");
  assert.equal(hear("hey benedict, next bus home?",false), "next bus home");
  assert.equal(hear("the next one",true), "the next one");
  assert.equal(duration("set a timer for twenty five minutes"), 1500);
});

test("capture the day, clock and duration without guessing AM/PM", () => {
  const film = appointment("add cinema tomorrow at seven thirty p m", now);
  assert.equal(localDate(film.start),"2027-01-01");
  assert.equal(film.start.getHours(),19);
  assert.equal(film.start.getMinutes(),30);
  assert.equal(film.end-film.start,7200000);
  assert.equal(appointment("schedule lunch today at 12 pm",now).start.getHours(),12);
  for (const t of ["six", "six am", "25:00", "13 pm", "9:60"]) {
    assert.ok(appointment("schedule lunch today at " + t,now).error);
  }
});

test("buses retain direction on follow-up and distinguish timetables from live estimates", () => {
  const home = busQuery("next bus home");
  assert.equal(home.home,true);
  assert.equal(busQuery("the next one",home).home,true);
  assert.equal(busQuery("with about the next one",home).skip,true);
  assert.equal(busQuery("what about tomorrow",home).tomorrow,true);
  const journey = {
    start:new Date(2026,11,31,7,30).toISOString(), arrival:new Date(2026,11,31,8),
    legs:[{line:"12", from:"School",time:new Date(2026,11,31,7,30),live:false},
          {line:"23", from:"Station",time:new Date(2026,11,31,7,45)}]
  };
  assert.match(busSummary(journey,5,now), /^Scheduled.*Leave at 07:25.*Change at Station to the 23.*08:00/);
  journey.legs[0].live = true;
  assert.match(busSummary(journey,5,now), /^Live estimate/);
});

test("briefing, study, walking time, timed tasks and calendar alerts are due independently", () => {
  const plan = {morning:"07:00",study:"07:00",alerts:true};
  const items = [{title:"Maths",date:"2027-01-01"}];
  const events = [{title:"Breakfast", start:new Date(+now+600000)}];
  const tasks = [{id:"id",text:"Pack",plannedAt:now.toISOString()}];
  const due = dueAlerts(now,plan,events,items,tasks,new Date(+now+30000));
  assert.equal(due.length,5);
  assert.match(due[1].text,/Maths, tomorrow/);
  assert.equal(dueAlerts(new Date(+now+60000),plan,events,items,tasks).length,0);
  assert.equal(dueAlerts(now,{},events,items,tasks).length,0);
});
