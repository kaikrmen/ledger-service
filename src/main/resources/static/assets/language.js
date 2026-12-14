import { byId } from "./elements.js";
import { words } from "./words.js";

const STORAGE_KEY = "ledger.language";
const locales = { en: "en", es: "es-MX" };

/** The address wins, then the last choice, and English is for everyone else. */
function firstLanguage() {
  const asked = new URLSearchParams(location.search).get("lang");
  if (asked in words) return asked;
  try {
    const remembered = localStorage.getItem(STORAGE_KEY);
    if (remembered in words) return remembered;
  } catch {
    // Storage can be switched off. The choice then lasts for this visit.
  }
  return "en";
}

let language = firstLanguage();

/** The sentences of the current language. */
export const say = () => words[language];
export const locale = () => locales[language];

/** The sign over a stall needs no "Seller:", and the market already says which country it is in. */
export const nameOf = ({ code, name }) =>
  say().accounts[code] ?? name.replace(/^Seller: |, Japan$/g, "");

export function shortNameOf({ code }) {
  const last = code.split(".").at(-1);
  return say().shortAccounts[last] ?? last;
}

/** Writes the fixed sentences of the page. The English ones are also in the HTML itself. */
export function writePage() {
  document.documentElement.lang = language;
  document.title = say().title;
  document.querySelector("meta[name=description]").content = say().description;
  document.querySelector("link[rel=canonical]").href =
    `https://ledger-service-kl.vercel.app/${language === "en" ? "" : `?lang=${language}`}`;
  for (const node of document.querySelectorAll("[data-words]")) {
    node.textContent = say()[node.dataset.words];
  }
  for (const node of document.querySelectorAll("[data-label]")) {
    node.setAttribute("aria-label", say()[node.dataset.label]);
  }
  for (const button of byId("languages").children) {
    button.setAttribute("aria-pressed", String(button.lang === language));
  }
}

function choose(chosen) {
  language = chosen;
  const address = new URL(location.href);
  if (chosen === "en") address.searchParams.delete("lang");
  else address.searchParams.set("lang", chosen);
  history.replaceState(null, "", address);
  try {
    localStorage.setItem(STORAGE_KEY, chosen);
  } catch {
    // Not remembered, but still changed.
  }
}

/** Every painted sign turns on its nail until only the edge shows, or back from there. */
async function turnSigns(keyframes) {
  if (matchMedia("(prefers-reduced-motion: reduce)").matches) return;
  const turns = [...document.querySelectorAll(".sign")].map((sign, index) =>
    sign.animate(keyframes, { duration: 170, delay: index * 45, easing: "ease-in-out", fill: "both" }),
  );
  await Promise.all(turns.map((turn) => turn.finished.catch(() => {})));
  return () => turns.forEach((turn) => turn.cancel());
}

/** Calls {@code rewrite} while the signs are edge on, so nobody sees the paint change. */
export function listenForLanguage(rewrite) {
  byId("languages").addEventListener("click", async ({ target }) => {
    const button = target.closest("button");
    if (!button || button.lang === language) return;
    const release = await turnSigns([{ transform: "none" }, { transform: "perspective(600px) rotateX(90deg)" }]);
    choose(button.lang);
    writePage();
    rewrite();
    const finish = await turnSigns([{ transform: "perspective(600px) rotateX(-90deg)" }, { transform: "none" }]);
    release?.();
    finish?.();
  });
}
