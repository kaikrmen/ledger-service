import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import { test } from "node:test";
import { money } from "../../main/resources/static/assets/money.js";
import { plan, stateAt, trips } from "../../main/resources/static/assets/weighing.js";
import { words } from "../../main/resources/static/assets/words.js";

const sale = [
  { accountId: "buyer", amountMinor: -12_400 },
  { accountId: "seller", amountMinor: 11_160 },
  { accountId: "fees", amountMinor: 1_240 },
];

test("amounts are written without floating point", () => {
  assert.equal(money(-5, "EUR"), "−0.05");
  assert.equal(money(123_456_789, "EUR"), "1,234,567.89");
  assert.equal(money(18_500, "JPY"), "18,500");
  assert.equal(money(9_007_199_254_740_991, "EUR"), "90,071,992,547,409.91");
});

test("a balanced transfer tips the scale and brings it back to level and zero", () => {
  const weighing = plan(sale);
  const halfway = stateAt(weighing, weighing.weights[1].landsAt - 1);
  assert.ok(halfway.tilt < -5);
  assert.equal(halfway.sumMinor, -12_400);

  const end = stateAt(weighing, weighing.settledAt);
  assert.equal(end.sumMinor, 0);
  assert.ok(Math.abs(end.tilt) < 0.2);
  assert.deepEqual(end.falls, [1, 1, 1]);
});

test("a transfer that does not balance stays tilted and shows the difference", () => {
  const weighing = plan(sale.slice(0, 2));
  const end = stateAt(weighing, weighing.endsAt);
  assert.equal(end.sumMinor, -1_240);
  assert.ok(end.tilt < -1);
});

test("at time zero nothing is on the pans, so running backwards undoes the transfer", () => {
  const start = stateAt(plan(sale), 0);
  assert.equal(start.sumMinor, 0);
  assert.equal(Math.abs(start.tilt), 0);
  assert.deepEqual(start.falls, [0, 0, 0]);
  assert.deepEqual(start.journeys, [0, 0]);
});

test("trips carry exactly what was paid and received", () => {
  assert.deepEqual(trips(sale), [
    { from: "buyer", to: "seller", amountMinor: 11_160 },
    { from: "buyer", to: "fees", amountMinor: 1_240 },
  ]);
  const crossed = trips([
    { accountId: "a", amountMinor: -70 },
    { accountId: "b", amountMinor: -30 },
    { accountId: "c", amountMinor: 50 },
    { accountId: "d", amountMinor: 50 },
  ]);
  assert.deepEqual(
    crossed.map(({ from, to, amountMinor }) => [from, to, amountMinor]),
    [["a", "c", 50], ["a", "d", 20], ["b", "d", 30]],
  );
});

test("both languages have every sentence, and the HTML starts with the English ones", async () => {
  const { en, es } = words;
  assert.deepEqual(Object.keys(es), Object.keys(en));
  for (const key of Object.keys(en)) {
    assert.equal(typeof es[key], typeof en[key], key);
    if (typeof en[key] === "string") assert.notEqual(es[key], en[key], key);
  }

  const html = (await readFile("src/main/resources/static/index.html", "utf8")).replace(/\s+/g, " ");
  const marked = [...html.matchAll(/data-words="(\w+)"[^>]*>([^<]*)</g)];
  assert.ok(marked.length > 10);
  for (const [, key, text] of marked) assert.equal(text.trim(), en[key], key);
  for (const [, label, key] of html.matchAll(/aria-label="([^"]+)" data-label="(\w+)"/g)) {
    assert.equal(label, en[key], key);
  }
  assert.ok(html.includes(`<title>${en.title}</title>`));
  assert.ok(html.includes(`name="description" content="${en.description}"`));
});
