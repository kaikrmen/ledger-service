const byId = (id) => document.getElementById(id);

function element(tag, { text, className } = {}, ...children) {
  const node = document.createElement(tag);
  if (text !== undefined) node.textContent = text;
  if (className) node.className = className;
  node.append(...children);
  return node;
}

/** Minor units to text with whole-number arithmetic only. Yen has no decimals, euro has two. */
function money(minor, currency) {
  const { maximumFractionDigits: decimals } = new Intl.NumberFormat("en", {
    style: "currency",
    currency,
  }).resolvedOptions();
  const digits = String(Math.abs(minor)).padStart(decimals + 1, "0");
  const whole = BigInt(digits.slice(0, digits.length - decimals)).toLocaleString("en");
  const fraction = decimals > 0 ? `.${digits.slice(-decimals)}` : "";
  return `${minor < 0 ? "-" : ""}${whole}${fraction}`;
}

const when = new Intl.DateTimeFormat("en", { dateStyle: "medium", timeStyle: "short" });

function moment(node, iso) {
  node.dateTime = iso;
  node.textContent = when.format(new Date(iso));
  return node;
}

function showChecks({ checks, accountsOutOfStep, eventsWaiting }) {
  const holds = accountsOutOfStep === 0 && checks.every(({ sumMinor }) => sumMinor === 0);
  const verdict = byId("verdict");
  verdict.textContent = holds ? "The books balance." : "The books do not balance.";
  verdict.classList.toggle("broken", !holds);

  const lines = checks.map(({ currency, postings, sumMinor }) => [
    `Sum of ${postings} ${currency} entries`,
    money(sumMinor, currency),
  ]);
  lines.push(
    ["Accounts whose balance differs from their entries", accountsOutOfStep],
    ["Events waiting to be published", eventsWaiting],
  );
  byId("checks").replaceChildren(
    ...lines.map(([label, value]) =>
      element("div", {}, element("dt", { text: label }), element("dd", { text: value })),
    ),
  );
}

function showAccounts({ accounts }) {
  const currencies = [...new Set(accounts.map(({ currency }) => currency))];
  byId("accounts").replaceChildren(
    ...currencies.map((currency) => {
      const own = accounts.filter((account) => account.currency === currency);
      const total = own.reduce((sum, { balanceMinor }) => sum + balanceMinor, 0);
      const rows = own.map(({ name, code, balanceMinor }) =>
        element(
          "tr",
          {},
          element("td", { text: name }),
          element("td", { text: code, className: "code" }),
          element("td", { text: money(balanceMinor, currency), className: "amount" }),
        ),
      );
      const foot = element(
        "tr",
        {},
        element("th", { text: "Total" }),
        element("td", { className: "code" }),
        element("td", { text: money(total, currency), className: "amount" }),
      );
      return element(
        "table",
        {},
        element("caption", { text: currency }),
        element("tbody", {}, ...rows),
        element("tfoot", {}, foot),
      );
    }),
  );
}

function showTransfers({ transfers, accounts }) {
  const names = new Map(accounts.map(({ id, name }) => [id, name]));
  byId("transfers").replaceChildren(
    ...transfers.map(({ description, currency, createdAt, postings }) => {
      const rows = postings.map(({ accountId, amountMinor }) =>
        element(
          "tr",
          {},
          element("td", { text: names.get(accountId) ?? "Another account" }),
          element("td", { text: money(amountMinor, currency), className: "amount" }),
        ),
      );
      return element(
        "li",
        {},
        element(
          "div",
          { className: "transfer-head" },
          element("h3", { text: description }),
          moment(element("time", { className: "when" }), createdAt),
        ),
        element("table", {}, element("tbody", {}, ...rows)),
      );
    }),
  );
}

try {
  const response = await fetch("/overview");
  if (!response.ok) throw new Error(response.status === 401 ? "This ledger is not public." : "The books could not be read.");
  const overview = await response.json();
  if (overview.accounts.length === 0) throw new Error("The books are empty. Open an account through the API.");
  showChecks(overview);
  showAccounts(overview);
  showTransfers(overview);
  moment(byId("as-of"), overview.asOf);
  byId("state").hidden = true;
  byId("books").hidden = false;
} catch (error) {
  byId("state").textContent =
    error instanceof TypeError ? "The server could not be reached. Reload to try again." : error.message;
}
