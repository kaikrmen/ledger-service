import { byId, element } from "./elements.js";
import { listenForLanguage, locale, nameOf, say, shortNameOf, writePage } from "./language.js";
import { closeStalls, openStalls, repaintStalls, weigh } from "./market.js";
import { money } from "./money.js";

const sum = (amounts) => amounts.reduce((total, amount) => total + amount, 0);
const join = (parts) => ({
  text: new Intl.ListFormat(locale(), { type: "conjunction" }).format(parts),
  isOne: parts.length === 1,
});

/**
 * What the page shows now. The caption is kept as a function, so that it can be told again
 * in the other language without weighing anything twice.
 */
const page = { books: null, currency: null, transferId: null, caption: () => say().asleep };

const accountsIn = (currency) => page.books.accounts.filter((account) => account.currency === currency);

function tell(caption) {
  page.caption = caption;
  byId("caption").textContent = caption();
}

async function loadBooks() {
  const response = await fetch("/overview").catch(() => null);
  if (!response) return tell(() => say().unreachable);
  if (response.status === 401) return tell(() => say().private);
  if (!response.ok) return tell(() => say().unreadable);
  const books = await response.json();
  if (books.accounts.length === 0) return tell(() => say().empty);

  page.books = books;
  byId("weigh-all").hidden = false;
  byId("weigh-all").addEventListener("click", () => weighMarket());
  byId("book").hidden = false;
  document.body.dataset.state = "open";
  visit(books.accounts[0].currency);
}

function visit(currency) {
  page.currency = currency;
  page.transferId = null;
  openStalls(accountsIn(currency), currency);
  writeSums();
  writeBook();
  weighMarket();
}

/** Everything that depends on the language and on the books. */
function rewrite() {
  byId("caption").textContent = page.caption();
  if (!page.books) return closeStalls();
  repaintStalls();
  writeSums();
  writeBook();
}

function writeSums() {
  const { accounts, checks, accountsOutOfStep } = page.books;
  if (accountsOutOfStep > 0 || checks.some(({ sumMinor }) => sumMinor !== 0)) {
    const [start, end] = document.querySelectorAll("h1 span");
    start.textContent = say().wrongStart;
    end.textContent = say().wrongEnd;
  }
  const signs = byId("currencies");
  const hadFocus = signs.contains(document.activeElement);
  signs.replaceChildren(
    ...[...new Set(accounts.map(({ currency }) => currency))].map((currency) => {
      const sumMinor = checks.find((check) => check.currency === currency)?.sumMinor ?? 0;
      const button = element(
        "button",
        { type: "button", class: "sign", "aria-pressed": String(currency === page.currency) },
        element("span", { text: say().marketIn(currency) }),
        element("strong", { text: say().sumOf(money(sumMinor, currency)) }),
      );
      button.addEventListener("click", () => visit(currency));
      return button;
    }),
  );
  if (hadFocus) signs.querySelector("[aria-pressed=true]").focus();
}

/** The trial balance: what some accounts have is exactly what the others are short of. */
function weighMarket() {
  const { currency } = page;
  mark(null);
  const held = accountsIn(currency).filter(({ balanceMinor }) => balanceMinor !== 0);
  weigh(
    held.map(({ id, balanceMinor }) => ({ accountId: id, amountMinor: balanceMinor })),
    { travels: false },
  );
  const below = held.filter(({ balanceMinor }) => balanceMinor < 0);
  const above = held.filter(({ balanceMinor }) => balanceMinor > 0);
  const total = (accounts) => sum(accounts.map(({ balanceMinor }) => Math.abs(balanceMinor)));
  tell(() => {
    const names = join(below.map(nameOf));
    return say().whole(currency, names.text, names.isOne, money(total(below), currency), money(total(above), currency));
  });
}

function weighTransfer({ id, description, currency, postings, reversesId }) {
  mark(id);
  const still = matchMedia("(prefers-reduced-motion: reduce)").matches;
  byId("market").scrollIntoView({ block: "nearest", behavior: still ? "auto" : "smooth" });

  // The mirror image of a reversal is the transfer it undoes. Playing that one backwards
  // takes the money home the way it came.
  if (reversesId) weigh(postings.map((p) => ({ ...p, amountMinor: -p.amountMinor })), { backwards: true });
  else weigh(postings);

  const accounts = new Map(page.books.accounts.map((account) => [account.id, account]));
  const part = ({ accountId, amountMinor }) => {
    const account = accounts.get(accountId);
    return `${account ? nameOf(account) : say().anotherAccount} ${money(Math.abs(amountMinor), currency)}`;
  };
  tell(() => {
    const payers = join(postings.filter((p) => p.amountMinor < 0).map(part));
    const receivers = join(postings.filter((p) => p.amountMinor > 0).map(part));
    return `${description}. ${reversesId ? say().undone(payers, receivers) : say().paid(payers, receivers)}`;
  });
}

function mark(transferId) {
  page.transferId = transferId;
  for (const row of byId("page").querySelectorAll("tbody")) {
    if (transferId !== null && row.dataset.transfer === transferId) row.setAttribute("aria-current", "true");
    else row.removeAttribute("aria-current");
  }
}

/**
 * Transfers down, accounts across. The service sends the latest transfers only, so a first
 * line brings forward what happened before them.
 */
function writeBook() {
  const { currency, books } = page;
  const accounts = accountsIn(currency);
  const own = books.transfers.filter((transfer) => transfer.currency === currency).reverse();
  const time = new Intl.DateTimeFormat(locale(), { day: "numeric", month: "short", hour: "2-digit", minute: "2-digit" });
  const amountIn = (transfer, id) =>
    sum(transfer.postings.filter(({ accountId }) => accountId === id).map(({ amountMinor }) => amountMinor));
  const forward = accounts.map(
    ({ id, balanceMinor }) => balanceMinor - sum(own.map((transfer) => amountIn(transfer, id))),
  );
  const figures = (amounts, blank) =>
    element(
      "tr",
      {},
      ...[...amounts, sum(amounts)].map((amount, column) =>
        element("td", {
          text: blank && amount === 0 && column < amounts.length ? "" : money(amount, currency),
          ...(amount < 0 && { class: "minus" }),
        }),
      ),
    );
  const across = (...content) =>
    element("tr", {}, element("th", { scope: "rowgroup", colspan: accounts.length + 1 }, ...content));

  const lines = own.map((transfer) => {
    // The service writes these in English, whatever language the page is in.
    const button = element("button", { type: "button", lang: "en", text: transfer.description });
    button.addEventListener("click", () => weighTransfer(transfer));
    return element(
      "tbody",
      { "data-transfer": transfer.id },
      across(button, element("time", { datetime: transfer.createdAt, text: time.format(new Date(transfer.createdAt)) })),
      figures(accounts.map(({ id }) => amountIn(transfer, id)), true),
    );
  });
  if (forward.some((amount) => amount !== 0)) {
    lines.unshift(element("tbody", {}, across(say().forward), figures(forward, true)));
  }

  byId("page").replaceChildren(
    element(
      "table",
      {},
      element("caption", { text: say().transfersIn(currency) }),
      element(
        "thead",
        {},
        element(
          "tr",
          {},
          ...accounts.map((account) =>
            element(
              "th",
              { scope: "col" },
              element("span", { class: "long", text: nameOf(account) }),
              element("span", { class: "short", text: shortNameOf(account) }),
            ),
          ),
          element("th", { scope: "col", text: say().sum }),
        ),
      ),
      ...lines,
      element("tfoot", {}, across(say().balance), figures(accounts.map(({ balanceMinor }) => balanceMinor), false)),
    ),
  );
  mark(page.transferId);

  const check = books.checks.find((one) => one.currency === currency);
  byId("facts").replaceChildren(
    ...[
      say().factSum(check?.postings ?? 0, currency, money(check?.sumMinor ?? 0, currency)),
      say().factBalances(books.accountsOutOfStep),
      say().factEvents(books.eventsWaiting),
    ].map((text) => element("li", { text })),
  );
}

writePage();
closeStalls();
listenForLanguage(rewrite);
void loadBooks();
