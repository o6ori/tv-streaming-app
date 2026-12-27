"use strict";
// Signing in with a code by email, connecting a TV, and what a person may do with their own account.
(() => {
  const SERVER = "https://frznttpagqjnabdftohp.supabase.co";
  // Meant to be public: it only lets a page ask, and the database decides who may see what.
  const PUBLIC_KEY = "sb_publishable_TIV3Kff6VgWP3YiU0Zq7eg_3Jr_lNzh";
  const KEPT = "curtainSignIn";
  const view = document.getElementById("view");

  // The part after # never goes to the page's host. It is taken out of the address so that it is not shared by accident.
  let tvCode = clean(location.hash.slice(1));
  if (location.hash) history.replaceState(null, "", location.pathname);
  let pass = kept();

  function clean(code) {
    return code.toUpperCase().replace(/[^A-Z0-9]/g, "").slice(0, 8);
  }
  function kept() {
    try {
      return JSON.parse(sessionStorage.getItem(KEPT));
    } catch {
      return null;
    }
  }
  function keep(session) {
    pass = session && { access: session.access_token, refresh: session.refresh_token, email: session.user.email };
    if (pass) sessionStorage.setItem(KEPT, JSON.stringify(pass));
    else sessionStorage.removeItem(KEPT);
  }

  class Problem extends Error {
    constructor(status, reason) {
      super(reason);
      this.status = status;
      this.reason = reason;
    }
  }

  async function ask(path, body, signedIn) {
    let response;
    try {
      response = await fetch(SERVER + path, {
        method: "POST",
        headers: { "Content-Type": "application/json", apikey: PUBLIC_KEY, ...(signedIn ? { Authorization: `Bearer ${pass.access}` } : {}) },
        body: JSON.stringify(body)
      });
    } catch {
      throw new Problem(0, "offline");
    }
    const text = await response.text();
    let answer = null;
    try {
      answer = text ? JSON.parse(text) : null;
    } catch {
      // Not JSON: the status says enough.
    }
    if (!response.ok) throw new Problem(response.status, answer?.error_code || answer?.message || answer?.code || "");
    return answer;
  }

  /** A call for the signed-in person; a pass that has run out is renewed once. */
  async function call(name, body = {}) {
    try {
      return await ask(`/rest/v1/rpc/${name}`, body, true);
    } catch (error) {
      if (error.status !== 401) throw error;
      try {
        keep(await ask("/auth/v1/token?grant_type=refresh_token", { refresh_token: pass.refresh }));
      } catch (refused) {
        if (refused.status === 0 || refused.status >= 500) throw refused;
        keep(null);
        throw new Problem(401, "signed_out");
      }
      return ask(`/rest/v1/rpc/${name}`, body, true);
    }
  }

  function inWords(error) {
    if (error.reason === "offline") return "No connection. Check your internet and try again.";
    if (error.reason === "signed_out") return "You were signed out. Please sign in again.";
    if (error.reason === "otp_expired") return "That code is wrong or too old. Check it, or ask for a new one.";
    if (error.reason === "email_address_not_authorized") return "Curtain can't send codes to this address yet. It is still being tested.";
    if (error.reason === "validation_failed" || error.reason === "email_address_invalid") return "That doesn't look like an email address.";
    if (error.status === 429) return "Too many tries. Wait a few minutes and try again.";
    return "Something went wrong. Try again in a moment.";
  }

  // Drawing: text only ever goes in as text.
  function el(tag, props = {}, ...children) {
    const node = Object.assign(document.createElement(tag), props);
    node.append(...children);
    return node;
  }
  function show(...nodes) {
    view.replaceChildren(...nodes);
    (view.querySelector("input") || view.querySelector("h1"))?.focus();
  }
  const title = (text) => el("h1", { tabIndex: -1 }, text);

  function button(text, action, className = "") {
    const node = el("button", { type: "button", className }, text);
    node.addEventListener("click", () => run(node, action));
    return node;
  }
  async function run(pressed, action) {
    view.querySelector(".problem")?.remove();
    pressed.disabled = true;
    try {
      await action();
    } catch (error) {
      if (!(error instanceof Problem)) throw error;
      if (error.reason === "signed_out") askEmail();
      view.append(el("p", { className: "problem", role: "alert" }, inWords(error)));
    } finally {
      pressed.disabled = false;
    }
  }
  function form(input, text, action) {
    const go = el("button", { type: "submit" }, text);
    const node = el("form", { noValidate: true }, el("label", { htmlFor: input.id }, input.title), input, go);
    input.removeAttribute("title");
    node.addEventListener("submit", (event) => {
      event.preventDefault();
      if (!go.disabled) void run(go, () => action(input.value.trim()));
    });
    return node;
  }

  function askEmail() {
    const input = el("input", { id: "email", title: "Your email address", type: "email", autocomplete: "email", inputMode: "email" });
    show(
      title("Sign in to Curtain"),
      el("p", {}, "We send you a code by email. There is no password."),
      form(input, "Send me a code", async (email) => {
        if (!/^\S+@\S+\.\S+$/.test(email)) throw new Problem(400, "validation_failed");
        await ask("/auth/v1/otp", { email, create_user: true });
        askCode(email);
      }),
      el("p", { className: "quiet" }, "Curtain keeps your profiles, watch history, My List and settings, so they are on all your TVs. It never keeps your service keys or source links.")
    );
  }

  function askCode(email) {
    const input = el("input", { id: "code", title: "Code from the email", className: "code", inputMode: "numeric", autocomplete: "one-time-code", maxLength: 10 });
    show(
      title("Check your email"),
      el("p", {}, `We sent a code to ${email}. It can take a minute, and it may be in your spam folder.`),
      form(input, "Sign in", async (code) => {
        keep(await ask("/auth/v1/verify", { type: "email", email, token: code.replace(/\D/g, "") }));
        await next();
      }),
      button("Use another address or send a new code", askEmail, "second")
    );
  }

  const next = () => (tvCode ? confirmTv() : account());

  function askTvCode() {
    const input = el("input", { id: "tv", title: "Code on your TV", className: "code", autocomplete: "off", autocapitalize: "characters", maxLength: 9 });
    show(
      title("Connect a TV"),
      form(input, "Continue", async (code) => {
        tvCode = clean(code);
        await confirmTv();
      }),
      button("Back", account, "second")
    );
  }

  async function confirmTv() {
    const code = tvCode;
    const found = code ? await call("find_tv_login", { p_code: code }) : null;
    tvCode = "";
    if (!found) {
      askTvCode();
      view.append(el("p", { className: "problem", role: "alert" }, "That code isn't valid any more. Look at the code your TV shows now."));
      return;
    }
    show(
      title("Connect this TV?"),
      el("p", { className: "tv" }, found.device_name || "A TV"),
      el("p", {}, `It will be signed in as ${pass.email} and can see your profiles and watch history.`),
      el("p", {}, el("strong", {}, "Only continue if this code is on a TV in front of you: "), `${code.slice(0, 4)} ${code.slice(4)}`),
      button("Connect", async () => {
        if (await call("approve_tv_login", { p_code: code })) {
          show(title("Your TV is connected"), el("p", {}, "Look at your TV: it signs in by itself in a few seconds."), button("My account", account, "second"));
        } else {
          await confirmTv();
        }
      }),
      button("Don't connect", account, "second")
    );
  }

  const day = (time) => new Date(time).toLocaleDateString(undefined, { year: "numeric", month: "long", day: "numeric" });

  async function account() {
    const tvs = await call("my_devices");
    const list = tvs.map((tv) =>
      el(
        "li",
        {},
        el("div", {}, el("strong", {}, tv.name || "TV"), el("div", { className: "quiet" }, `Last used ${day(tv.last_seen)}`)),
        button(
          "Disconnect",
          async () => {
            await call("disconnect_device", { p_installation_id: tv.installation_id });
            await account();
          },
          "second small"
        )
      )
    );
    show(
      title("Your account"),
      el("p", { className: "quiet" }, pass.email),
      button("Connect a TV", askTvCode),
      el("h2", {}, "Your TVs"),
      list.length ? el("ul", {}, ...list) : el("p", { className: "quiet" }, "No TV is connected yet."),
      el("p", { className: "quiet" }, "A TV you disconnect can take up to an hour to notice. What is stored on it stays there."),
      el("h2", {}, "Your data"),
      button("Download my data", download, "second"),
      button("Sign out on this phone", signOut, "second"),
      button("Delete my account", confirmDelete, "second")
    );
  }

  async function download() {
    const data = await call("export_my_data");
    const address = URL.createObjectURL(new Blob([JSON.stringify(data, null, 2)], { type: "application/json" }));
    el("a", { href: address, download: "curtain-my-data.json" }).click();
    setTimeout(() => URL.revokeObjectURL(address), 60000);
  }

  async function signOut() {
    await ask("/auth/v1/logout?scope=local", {}, true).catch(() => {});
    keep(null);
    askEmail();
  }

  function confirmDelete() {
    show(
      title("Delete your account?"),
      el("p", {}, "This removes your email address, profiles, watch history, My List and settings from our server, and signs out all your TVs. It can't be undone."),
      el("p", {}, "What is stored on each TV stays on that TV."),
      button(
        "Delete everything",
        async () => {
          try {
            await call("delete_my_account");
          } catch (error) {
            if (error.reason !== "sign_in_again") throw error;
            keep(null);
            askEmail();
            view.append(el("p", { className: "problem", role: "alert" }, "To be safe, sign in once more and then delete your account."));
            return;
          }
          keep(null);
          show(title("Your account is deleted"), el("p", {}, "Nothing of it is left on our server."));
        },
        "danger"
      ),
      button("Keep my account", account, "second")
    );
  }

  if (pass) {
    next().catch((error) => {
      askEmail();
      if (error instanceof Problem) view.append(el("p", { className: "problem", role: "alert" }, inWords(error)));
    });
  } else {
    askEmail();
  }
})();
