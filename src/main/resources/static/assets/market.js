import { byId, drawing, element } from "./elements.js";
import { nameOf, say } from "./language.js";
import { money } from "./money.js";
import { plan, stateAt } from "./weighing.js";

/** Awning and weight share a colour, so a weight on the pan shows whose it is. */
const colours = [
  { cloth: "#e4432b", text: "#fff" },
  { cloth: "#1f7a49", text: "#fff" },
  { cloth: "#f78fb0", text: "#0f3d33" },
  { cloth: "#2f6fe0", text: "#fff" },
  { cloth: "#0f3d33", text: "#fff" },
  { cloth: "#f0883a", text: "#0f3d33" },
];

const goods = {
  "eur.bank": "bank",
  "eur.buyers": "buyers",
  "eur.fees": "fees",
  "eur.seller.pottery": "pottery",
  "eur.seller.prints": "prints",
  "jpy.bank": "jp-bank",
  "jpy.buyers": "jp-buyers",
  "jpy.seller.paper": "jp-seller",
};

const MAX_STALLS = 6;
const PIVOT = { x: 380, y: 146 };
const ARM = 296;

const still = matchMedia("(prefers-reduced-motion: reduce)");
const market = byId("market");

let stalls = new Map();
let currency = "EUR";
let frame = 0;
let onScreen = true;
new IntersectionObserver(([entry]) => (onScreen = entry.isIntersecting)).observe(market);

/** Opens the stalls of one currency, half of them on each side of the scale. */
export function openStalls(accounts, newCurrency) {
  currency = newCurrency;
  const shown = accounts.slice(0, MAX_STALLS);
  stalls = new Map(shown.map((account, index) => [account.id, stall(account, colours[index])]));
  const items = [...stalls.values()].map(({ item }) => item);
  const half = Math.floor(items.length / 2);
  byId("stalls-left").replaceChildren(...items.slice(0, half));
  byId("stalls-right").replaceChildren(...items.slice(half));
}

/** What the visitor sees until the books arrive: five stalls with the shutters down. */
export function closeStalls() {
  const closed = colours.slice(0, 5).map((colour) => stall(null, colour).item);
  byId("stalls-left").replaceChildren(...closed.slice(0, 2));
  byId("stalls-right").replaceChildren(...closed.slice(2));
}

/** Paints the names again, in the language that is now on. */
export function repaintStalls() {
  for (const { name, account } of stalls.values()) name.textContent = nameOf(account);
}

/** A stall for an account, or a closed one while there is none. */
function stall(account, colour) {
  const use = (id) => drawing("use", { href: `/assets/market.svg#${id}` });
  const picture = drawing(
    "svg",
    { viewBox: "0 0 240 350", "aria-hidden": "true" },
    use("stall-back"),
    use(`goods-${goods[account?.code] ?? "other"}`),
    use("stall-front"),
  );
  picture.style.color = colour.cloth;
  const name = element("span", { text: account ? nameOf(account) : say().closed });
  const item = element(
    "li",
    { class: "stall" },
    picture,
    element("span", { class: "shutter", "aria-hidden": "true" }),
    element(
      "p",
      { class: "sign" },
      name,
      element("strong", { text: account ? money(account.balanceMinor, currency) : "\u00a0" }),
    ),
  );
  return { item, colour, name, account };
}

/**
 * Puts postings on the scale and plays what happens. Backwards starts with everything
 * weighed and ends with empty pans: that is a reversal.
 */
export function weigh(postings, { backwards = false, travels = true } = {}) {
  cancelAnimationFrame(frame);
  const weighing = plan(postings);
  const end = travels ? weighing.endsAt : weighing.settledAt;
  const scene = setScene(weighing, travels);

  if (still.matches) {
    scene.show(weighing.settledAt);
    return;
  }
  let elapsed = 0;
  let last = performance.now();
  const step = (now) => {
    // Time stands still while nobody can see the market.
    if (onScreen) elapsed += Math.min(now - last, 50);
    last = now;
    scene.show(backwards ? Math.max(0, end - elapsed) : Math.min(end, elapsed));
    if (elapsed < end) frame = requestAnimationFrame(step);
  };
  scene.show(backwards ? end : 0);
  frame = requestAnimationFrame(step);
}

function setScene(weighing, travels) {
  const sides = { left: [], right: [] };
  weighing.weights.forEach((weight, index) =>
    sides[weight.amountMinor < 0 ? "left" : "right"].push({ ...weight, index }),
  );
  const pieces = [
    ...stack(sides.left, byId("weights-left")),
    ...stack(sides.right, byId("weights-right")),
  ];
  const tags = travels ? weighing.trips.map((trip) => ({ node: tag(trip), path: route(trip) })) : [];
  byId("tags").replaceChildren(...tags.map(({ node }) => node));

  const show = (time) => {
    const { tilt, sumMinor, falls, journeys } = stateAt(weighing, time);
    const radians = (tilt * Math.PI) / 180;
    const [dx, dy] = [ARM * Math.cos(radians), ARM * Math.sin(radians)];
    byId("beam").setAttribute("transform", `rotate(${tilt} ${PIVOT.x} ${PIVOT.y})`);
    byId("needle").setAttribute("transform", `rotate(${tilt * 3} ${PIVOT.x} 112)`);
    byId("pupils").setAttribute("transform", `translate(${tilt * 0.45} ${Math.abs(tilt) * 0.3})`);
    byId("pan-left").setAttribute("transform", `translate(${PIVOT.x - dx} ${PIVOT.y + 4 - dy})`);
    byId("pan-right").setAttribute("transform", `translate(${PIVOT.x + dx} ${PIVOT.y + 4 + dy})`);
    byId("difference").textContent = money(sumMinor, currency);
    byId("scale").dataset.level = String(sumMinor === 0 && Math.abs(tilt) < 1.5);
    byId("scale").dataset.zero = String(sumMinor === 0);

    for (const { node, index } of pieces) {
      node.style.translate = `0 ${(falls[index] - 1) * 260}px`;
      node.style.opacity = falls[index] === 0 ? 0 : 1;
    }
    tags.forEach(({ node, path }, index) => {
      const done = journeys[index];
      const moving = path && done > 0 && done < 1;
      node.style.opacity = moving ? 1 : 0;
      if (moving) node.style.translate = path(done);
    });
  };
  return { show };
}

/** Draws the weights of one pan, two to a row. A single one is drawn larger. */
function stack(weights, pan) {
  const size = weights.length === 1 ? { width: 176, height: 98, font: 38 } : { width: 126, height: 76, font: 29 };
  const pieces = weights.map(({ accountId, amountMinor, index }, position) => {
    const row = Math.floor(position / 2);
    const alone = position === weights.length - 1 && position % 2 === 0;
    const x = alone ? 0 : (position % 2 === 0 ? -0.5 : 0.5) * (size.width + 4);
    const y = 234 - row * (size.height + 2);
    return { index, node: weight(x, y, size, money(amountMinor, currency), stalls.get(accountId)?.colour) };
  });
  pan.replaceChildren(...pieces.map(({ node }) => node));
  return pieces;
}

function weight(x, y, { width, height, font }, text, colour = colours[4]) {
  const [left, top] = [x - width / 2, y - height];
  const body = (from, to) =>
    `M${from} ${y}L${from + 8} ${top + 22}q2-10 12-10H${to - 20}q10 0 12 10L${to} ${y}z`;
  return drawing(
    "g",
    {},
    drawing("path", { fill: "#0f3d33", d: `M${x - 22} ${top + 14}v-8q0-12 22-12t22 12v8z` }),
    drawing("path", { fill: colour.cloth, d: body(left, left + width) }),
    drawing("path", { fill: "#0f3d33", opacity: 0.22, d: `M${left} ${y}L${left + 8} ${top + 22}q2-10 12-10h6L${left + 16} ${y}z` }),
    drawing("text", { x, y: y - height * 0.28, fill: colour.text, "font-size": font, "text-anchor": "middle", text }),
  );
}

function tag({ to, amountMinor }) {
  const node = element("span", { class: "tag", text: money(amountMinor, currency) });
  const colour = stalls.get(to)?.colour ?? colours[4];
  node.style.background = colour.cloth;
  node.style.color = colour.text;
  return node;
}

/** The curve from one stall to another, or nothing if one of them is not in the picture. */
function route({ from, to }) {
  const counter = (id) => {
    const item = stalls.get(id)?.item;
    if (!item) return null;
    const [box, origin] = [item.getBoundingClientRect(), market.getBoundingClientRect()];
    return { x: box.left - origin.left + box.width / 2, y: box.top - origin.top + box.height * 0.5 };
  };
  const [start, end] = [counter(from), counter(to)];
  if (!start || !end) return null;
  // High enough to pass over the pans, lower for short trips.
  const top = Math.min(start.y, end.y) - Math.min(460, 120 + Math.abs(end.x - start.x) * 0.5);
  return (done) => {
    const t = done * done * (3 - 2 * done);
    const along = (a, b, c) => (1 - t) ** 2 * a + 2 * (1 - t) * t * b + t ** 2 * c;
    return `calc(${along(start.x, (start.x + end.x) / 2, end.x)}px - 50%) calc(${along(start.y, top, end.y)}px - 50%)`;
  };
}
