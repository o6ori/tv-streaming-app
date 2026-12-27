package com.nuvio.tv.core.server

import android.content.Context
import android.content.res.Configuration
import com.google.gson.Gson
import com.nuvio.tv.R
import java.util.Locale

/** The page behind the code: one card for each part, each with one field and one button. Loads nothing from elsewhere. */
object SetupWebPage {

    fun html(base: Context, sections: Set<SetupSection>, token: String): String {
        val tag = base.getSharedPreferences("app_locale", Context.MODE_PRIVATE).getString("locale_tag", null)
        val context = if (tag.isNullOrEmpty()) base else base.createConfigurationContext(
            Configuration(base.resources.configuration).apply { setLocale(Locale.forLanguageTag(tag)) }
        )
        fun s(id: Int) = escape(context.getString(id))
        fun field(id: String, label: Int, button: Int, secret: Boolean) = """
<label for="$id">${s(label)}</label>
<input id="$id" type="${if (secret) "password" else "url"}" autocomplete="off" autocapitalize="none" autocorrect="off" spellcheck="false">
<button id="$id-send">${s(button)}</button>
<p class="note" id="$id-note" role="status"></p>"""

        val cards = SetupSection.entries.filter { it in sections }.joinToString("") { section ->
            when (section) {
                SetupSection.SERVICES -> card(s(R.string.setup_web_services), s(R.string.setup_web_services_body)) {
                    """<label for="service">${s(R.string.setup_web_service)}</label><select id="service"></select>""" +
                        field("key", R.string.setup_web_key, R.string.setup_web_connect, secret = true)
                }
                SetupSection.LINKS -> card(s(R.string.setup_web_links), s(R.string.setup_web_links_body)) {
                    """<ul id="addons"></ul>""" + field("link", R.string.setup_web_link, R.string.setup_web_send, secret = false)
                }
                SetupSection.SPORTS -> card(s(R.string.setup_web_sports), s(R.string.setup_web_sports_body)) {
                    """<ul id="sports-links"></ul>""" + field("sports", R.string.setup_web_link, R.string.setup_web_save, secret = false)
                }
                SetupSection.GAMES -> card(s(R.string.setup_web_games), s(R.string.setup_web_games_body)) {
                    """<p><a href="https://highlightly.net/login" target="_blank" rel="noreferrer">highlightly.net</a></p>""" +
                        field("games", R.string.setup_web_key, R.string.setup_web_save, secret = true)
                }
                SetupSection.TMDB -> card(s(R.string.setup_web_tmdb), s(R.string.setup_web_tmdb_body)) {
                    field("tmdb", R.string.setup_web_key, R.string.setup_web_save, secret = true)
                }
                SetupSection.SCORES -> card(s(R.string.setup_web_scores), s(R.string.setup_web_scores_body)) {
                    field("scores", R.string.setup_web_key, R.string.setup_web_save, secret = true)
                }
                SetupSection.WARNINGS -> card(s(R.string.setup_web_warnings), s(R.string.setup_web_warnings_body)) {
                    field("warnings", R.string.setup_web_key, R.string.setup_web_save, secret = true)
                }
                SetupSection.TRACKERS -> card(s(R.string.setup_web_trackers), s(R.string.setup_web_trackers_body)) {
                    """<h3>Trakt</h3><p>${s(R.string.setup_web_trakt_body)}</p><p><a href="https://app.trakt.tv/settings/apps/api" target="_blank" rel="noreferrer">app.trakt.tv/settings/apps/api</a></p>
<p>${s(R.string.setup_web_redirect)} <code>urn:ietf:wg:oauth:2.0:oob</code></p>""" +
                        field("trakt", R.string.setup_web_client_id, R.string.setup_web_save, secret = true) +
                        """<h3>Simkl</h3><p>${s(R.string.setup_web_simkl_body)}</p><p><a href="https://simkl.com/settings/developer/new/" target="_blank" rel="noreferrer">simkl.com/settings/developer/new</a></p>""" +
                        field("simkl", R.string.setup_web_client_id, R.string.setup_web_save, secret = true)
                }
                SetupSection.ANILIST -> card(s(R.string.setup_web_anilist), s(R.string.setup_web_anilist_body)) {
                    """<p><a href="https://anilist.co/settings/developer" target="_blank" rel="noreferrer">anilist.co/settings/developer</a></p>
<p>${s(R.string.setup_web_redirect)} <code>https://anilist.co/api/v2/oauth/pin</code></p>
<label for="anilist-number">${s(R.string.setup_web_anilist_number)}</label><input id="anilist-number" inputmode="numeric" autocomplete="off">
<button id="anilist-open">${s(R.string.setup_web_anilist_open)}</button>""" +
                        field("anilist", R.string.setup_web_anilist_token, R.string.setup_web_connect, secret = true)
                }
                SetupSection.REPORT -> card(s(R.string.setup_web_report), s(R.string.setup_web_report_body)) {
                    """<button id="copy">${s(R.string.setup_web_report_copy)}</button><button id="save">${s(R.string.setup_web_report_save)}</button>
<p class="note" id="report-note" role="status"></p><label for="report">${s(R.string.setup_web_report)}</label><textarea id="report" rows="18" readonly></textarea>"""
                }
                SetupSection.PIN -> card(s(R.string.setup_web_pin), s(R.string.setup_web_pin_body)) {
                    field("pin", R.string.setup_web_key, R.string.setup_web_pin_remove, secret = true)
                }
                SetupSection.BACKUP -> card(s(R.string.setup_web_backup), s(R.string.setup_web_backup_body)) {
                    """<ul id="backups"></ul><input id="file" type="file" accept=".json,application/json" hidden>
<button id="choose">${s(R.string.setup_web_restore)}</button><p class="note" id="file-note" role="status"></p>"""
                }
            }
        }
        val words = mapOf(
            SetupAnswer.SAVED to R.string.setup_web_saved,
            SetupAnswer.SAVED_NO_PAID_PLAN to R.string.setup_web_no_paid_plan,
            SetupAnswer.REFUSED to R.string.setup_web_refused,
            SetupAnswer.UNREACHABLE to R.string.setup_web_unreachable,
            SetupAnswer.WRONG_SHAPE to R.string.setup_web_wrong_shape,
            SetupAnswer.NOT_A_LINK to R.string.setup_web_not_a_link,
            SetupAnswer.NOT_AN_ADDON to R.string.setup_web_not_an_addon,
            SetupAnswer.NOT_SPORTS to R.string.setup_web_not_sports,
            SetupAnswer.TORRENT to R.string.setup_web_torrent,
            SetupAnswer.PLAYING to R.string.setup_web_playing,
            SetupAnswer.ASK_ON_TV to R.string.setup_web_ask_on_tv,
            SetupAnswer.ADDED to R.string.setup_web_added,
            SetupAnswer.NOT_ADDED to R.string.setup_web_not_added,
            SetupAnswer.CHECK_TV to R.string.setup_web_check_tv,
            SetupAnswer.PIN_REMOVED to R.string.setup_web_pin_removed,
            SetupAnswer.NOT_THE_KEY to R.string.setup_web_not_the_key,
            SetupAnswer.NOT_A_BACKUP to R.string.setup_web_not_a_backup
        ).entries.associate { it.key.name to context.getString(it.value) } + mapOf(
            "working" to context.getString(R.string.setup_web_working),
            "closed" to context.getString(R.string.setup_web_closed),
            "connected" to context.getString(R.string.setup_web_connected),
            "keySaved" to context.getString(R.string.setup_web_key_saved),
            "copied" to context.getString(R.string.setup_web_report_copied),
            "download" to context.getString(R.string.setup_web_download)
        )
        return """<!DOCTYPE html>
<html ${WebPageDirection.htmlAttributes(base)}>
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width, initial-scale=1.0">
<meta name="referrer" content="no-referrer">
<title>${s(R.string.setup_phone_title)}</title>
<style>
* { box-sizing: border-box; margin: 0; padding: 0; }
body { font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif; background: #0b0b0d; color: #f5f5f7; line-height: 1.5; padding: 24px 16px 64px; }
main { max-width: 560px; margin: 0 auto; display: grid; gap: 16px; }
h1 { font-size: 1.6rem; margin-bottom: 4px; }
h2 { font-size: 1.1rem; margin-bottom: 4px; }
section { background: #17171a; border-radius: 16px; padding: 20px; }
p, label { color: #b4b4ba; font-size: .95rem; }
label { display: block; margin-top: 14px; }
input, select, textarea { width: 100%; margin-top: 6px; padding: 14px; font-size: 16px; border-radius: 10px; border: 1px solid #55555e; background: #0b0b0d; color: #f5f5f7; }
button { width: 100%; margin-top: 12px; padding: 14px; font-size: 1rem; font-weight: 600; border: 0; border-radius: 10px; background: #f5f5f7; color: #0b0b0d; }
button:disabled { opacity: .45; }
:focus-visible { outline: 3px solid #7aa7ff; outline-offset: 2px; }
ul { list-style: none; } li { padding: 10px 0; border-bottom: 1px solid #2a2a30; overflow-wrap: anywhere; }
a { color: #9dbdff; }
.note { margin-top: 10px; min-height: 1.4em; color: #f5f5f7; }
</style>
</head>
<body>
<main>
<header><h1>${s(R.string.setup_phone_title)}</h1><p>${s(R.string.setup_web_intro)}</p></header>
$cards
</main>
<script>
const words = ${Gson().toJson(words)}, token = '$token', el = id => document.getElementById(id);
const say = (id, word) => { const e = el(id + '-note'); if (e) e.textContent = words[word] || ''; };
async function ask(path, body) {
  const r = await fetch(path, { method: body === undefined ? 'GET' : 'POST', headers: { '${SetupServer.TOKEN_HEADER}': token }, body });
  if (!r.ok) throw new Error(r.status);
  return r.json();
}
function row(list, text, href) {
  const li = document.createElement('li'); li.textContent = text;
  if (href) { const a = document.createElement('a'); a.href = href; a.textContent = words.download; a.setAttribute('download', ''); li.append(' ', a); }
  list.append(li);
}
async function refresh() {
  const s = await ask('/api/state');
  if (el('service')) {
    const chosen = el('service').value; el('service').replaceChildren();
    s.services.forEach(x => { const o = new Option(x.name + (x.connected ? ' (' + words.connected + ')' : ''), x.id); el('service').add(o); });
    if (chosen) el('service').value = chosen;
  }
  if (el('addons')) { el('addons').replaceChildren(); s.addons.forEach(x => row(el('addons'), x)); }
  if (el('sports-links')) { el('sports-links').replaceChildren(); s.sports.forEach(x => row(el('sports-links'), x)); }
  if (el('tmdb') && s.hasTmdbKey) el('tmdb').placeholder = words.keySaved;
  if (el('scores') && s.hasScoresKey) el('scores').placeholder = words.keySaved;
  if (el('games') && s.hasGamesKey) el('games').placeholder = words.keySaved;
  if (el('warnings') && s.hasWarningsKey) el('warnings').placeholder = words.keySaved;
  if (el('trakt') && s.hasTraktApp) el('trakt').placeholder = words.keySaved;
  if (el('simkl') && s.hasSimklApp) el('simkl').placeholder = words.keySaved;
  if (el('anilist') && s.hasAniList) el('anilist').placeholder = words.connected;
  if (el('backups')) { el('backups').replaceChildren(); s.backups.forEach(x => row(el('backups'), x.name, '/backup/' + encodeURIComponent(x.id) + '?t=' + token)); }
}
const wait = ms => new Promise(r => setTimeout(r, ms));
async function send(id, path, make, done) {
  const input = el(id), value = input.value.trim(); if (!value) { input.focus(); return; }
  const button = el(id + '-send'); button.disabled = true; say(id, 'working');
  try {
    let answer = (await ask(path, JSON.stringify(make(value)))).answer; say(id, answer);
    while (answer === 'ASK_ON_TV') { await wait(1500); answer = (await ask('/api/addon')).answer; }
    say(id, answer);
    if (['SAVED', 'SAVED_NO_PAID_PLAN', 'ADDED', 'PLAYING', 'PIN_REMOVED'].includes(answer)) { input.value = ''; if (done) done(); }
    if (answer !== 'PLAYING') await refresh();
  } catch (e) { say(id, 'closed'); }
  button.disabled = false;
}
const on = (id, path, make, done) => { if (!el(id)) return; el(id + '-send').onclick = () => send(id, path, make, done); el(id).onkeydown = e => { if (e.key === 'Enter') send(id, path, make, done); }; };
on('key', '/api/service', key => ({ id: el('service').value, key }));
on('tmdb', '/api/tmdb', key => ({ key }));
on('scores', '/api/scores', key => ({ key }));
on('games', '/api/games', key => ({ key }));
on('warnings', '/api/warnings', key => ({ key }));
on('trakt', '/api/tracker', id => ({ service: 'trakt', id }));
on('simkl', '/api/tracker', id => ({ service: 'simkl', id }));
on('anilist', '/api/anilist', token => ({ token }));
if (el('anilist-open')) el('anilist-open').onclick = () => {
  const number = el('anilist-number').value.replace(/[^0-9]/g, ''); if (!number) { el('anilist-number').focus(); return; }
  window.open('https://anilist.co/api/v2/oauth/authorize?client_id=' + number + '&response_type=token', '_blank', 'noreferrer');
};
on('pin', '/api/pin', key => ({ key }));
on('link', '/api/link', link => ({ link }));
on('sports', '/api/sports', link => ({ link }));
if (el('choose')) {
  el('choose').onclick = () => el('file').click();
  el('file').onchange = async () => {
    const f = el('file').files[0]; if (!f) return; say('file', 'working');
    try { say('file', (await ask('/api/restore', await f.text())).answer); } catch (e) { say('file', String(e.message) === '400' ? 'NOT_A_BACKUP' : 'closed'); }
    el('file').value = '';
  };
}
if (el('report')) {
  say('report', 'working');
  ask('/api/report').then(r => { el('report').value = r.report; say('report', ''); }).catch(() => say('report', 'closed'));
  // The clipboard is closed to pages without https, so the text is selected and copied the old way.
  el('copy').onclick = () => { el('report').select(); if (document.execCommand('copy')) say('report', 'copied'); };
  el('save').onclick = () => {
    const a = document.createElement('a'); a.href = URL.createObjectURL(new Blob([el('report').value], { type: 'text/plain' }));
    a.download = 'curtain-report.txt'; a.click(); setTimeout(() => URL.revokeObjectURL(a.href), 1000);
  };
}
refresh().catch(() => {});
</script>
</body>
</html>"""
    }

    private fun card(title: String, body: String, content: () -> String) =
        "<section><h2>$title</h2><p>$body</p>${content()}</section>"

    private fun escape(text: String): String = text
        .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;")
}
