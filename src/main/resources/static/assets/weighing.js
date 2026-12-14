/**
 * The weighing of a set of postings as a pure function of time. Nothing in here knows about
 * the page. Running the time backwards takes every weight off again, which is what a
 * reversal does to a transfer.
 */

const STEP = 430;
const FALL = 300;
const SETTLE = 1100;
const TRAVEL = 950;
const NEXT_TRIP = 260;
const MAX_TILT = 15;

const sum = (postings) => postings.reduce((total, { amountMinor }) => total + amountMinor, 0);
const clamp = (value) => Math.min(1, Math.max(0, value));

/** How far a beam has followed a push, some seconds after it: past the mark, then to rest. */
const swing = (seconds) =>
  seconds <= 0 ? 0 : 1 - Math.exp(-4.6 * seconds) * Math.cos(8.5 * seconds);

/** Splits a transfer into single trips: who pays how much to whom. */
export function trips(postings) {
  const payers = postings.filter((p) => p.amountMinor < 0).map((p) => ({ ...p, left: -p.amountMinor }));
  const receivers = postings.filter((p) => p.amountMinor > 0).map((p) => ({ ...p, left: p.amountMinor }));
  const found = [];
  while (payers.length > 0 && receivers.length > 0) {
    const [payer, receiver] = [payers[0], receivers[0]];
    const amountMinor = Math.min(payer.left, receiver.left);
    found.push({ from: payer.accountId, to: receiver.accountId, amountMinor });
    payer.left -= amountMinor;
    receiver.left -= amountMinor;
    if (payer.left === 0) payers.shift();
    if (receiver.left === 0) receivers.shift();
  }
  return found;
}

/** What is paid goes on the left pan first. What is received then joins it on the right. */
export function plan(postings) {
  const ordered = [
    ...postings.filter((p) => p.amountMinor < 0),
    ...postings.filter((p) => p.amountMinor > 0),
  ];
  const weights = ordered.map((posting, index) => ({ ...posting, landsAt: index * STEP + FALL }));
  const settledAt = (weights.at(-1)?.landsAt ?? 0) + SETTLE;
  const ways = trips(postings).map((trip, index) => ({ ...trip, leavesAt: settledAt + index * NEXT_TRIP }));
  return {
    weights,
    trips: ways,
    heaviest: Math.max(1, -sum(ordered.filter((p) => p.amountMinor < 0)), sum(ordered.filter((p) => p.amountMinor > 0))),
    settledAt,
    endsAt: (ways.at(-1)?.leavesAt ?? settledAt) + TRAVEL,
  };
}

export function stateAt({ weights, trips, heaviest }, time) {
  return {
    /** Degrees, clockwise. Negative means that the left pan is the lower one. */
    tilt: weights.reduce(
      (angle, { amountMinor, landsAt }) =>
        angle + (amountMinor / heaviest) * MAX_TILT * swing((time - landsAt) / 1000),
      0,
    ),
    /** The running sum of everything that lies on the pans. */
    sumMinor: sum(weights.filter(({ landsAt }) => landsAt <= time)),
    /** For each weight: 0 is out of sight above the pan, 1 is on it. */
    falls: weights.map(({ landsAt }) => clamp((time - landsAt + FALL) / FALL) ** 2),
    /** For each trip: 0 is at the payer, 1 is at the receiver. */
    journeys: trips.map(({ leavesAt }) => clamp((time - leavesAt) / TRAVEL)),
  };
}
