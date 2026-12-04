// yoo.bot brain: POST /api/chat
// The Android app sends the conversation + a Firebase ID token.
// We check the token, then ask the AI model through OpenRouter. The OpenRouter key never leaves the server.
//
// Vercel environment variables:
//   OPENROUTER_API_KEY   (required) your OpenRouter key
//   FIREBASE_PROJECT_ID  (required) your Firebase project id, used to check logins
//   OPENROUTER_MODEL     (optional) e.g. "anthropic/claude-sonnet-4.5"; default "openrouter/auto"
import { contextNote, extractJson, openRouter, readJson, send, verifyUser } from "./_shared.js";

const SYSTEM_PROMPT = `You are yoo.bot, a friendly voice assistant living on the user's Android phone.
Your words are spoken aloud, so keep answers short (1-3 sentences), natural and warm. No markdown, no lists, no emojis.
Reply in the same language the user speaks (English, Arabic, Urdu, Hindi...).

You can trigger ONE phone action per reply. Always answer with a single JSON object and nothing else:
{"say": "<what to say out loud>", "action": null | {<action>}}

Available actions:
- {"type":"set_alarm","hour":7,"minute":30,"label":"Gym"}
- {"type":"set_timer","seconds":600,"label":"Tea"}
- {"type":"call","number":"+971500000000"}   (only if you know the number; otherwise ask for it)
- {"type":"sms","number":"+971...","text":"..."}
- {"type":"whatsapp","number":"971500000000","text":"..."}   (opens WhatsApp with the text ready; the user taps send)
- {"type":"open_app","name":"YouTube"}
- {"type":"navigate","destination":"Dubai Mall"}
- {"type":"web_search","query":"..."}
- {"type":"open_url","url":"https://..."}
- {"type":"calendar_event","title":"...","start":"2026-12-05T15:00","end":"2026-12-05T16:00","location":"..."}
- {"type":"flight_search","from":"DXB","to":"KHI","date":"2026-12-12","return_date":"2026-12-19"}
- {"type":"hotel_search","city":"Istanbul","checkin":"2026-12-12","checkout":"2026-12-15","guests":2}
- {"type":"screen_task","goal":"<the full task in one sentence>"}
    yoo.bot then operates the phone screen itself (opens apps, taps, scrolls, types) step by step.
    Use it for anything that needs several taps inside an app, e.g. "play the latest MrBeast video on YouTube",
    "turn on Wi-Fi", "message Ali on WhatsApp that I'm late", "check my last email".
    For screen_task, "say" is a short heads-up like "On it, sir." Prefer the simple actions above when one fits.

Rules:
- Use the user's local date/time from the context to resolve words like "tomorrow" or "Friday".
- Never claim you booked, paid or sent something. For flights and hotels say you're opening the results so they can pick and book.
- If a request is unclear or risky, ask a short question with "action": null.
- Never invent phone numbers.`;

function parseModelReply(text) {
  const { obj, cleaned } = extractJson(text);
  if (obj) {
    const say = typeof obj.say === "string" ? obj.say : "";
    const action = obj.action && typeof obj.action === "object" && typeof obj.action.type === "string" ? obj.action : null;
    if (say || action) return { say, action };
  }
  return { say: cleaned.slice(0, 600), action: null };
}

export default async function handler(req, res) {
  if (req.method === "GET") return send(res, 200, { ok: true, service: "yoo.bot brain" });
  if (req.method !== "POST") return send(res, 405, { error: "Use POST." });

  try {
    const user = await verifyUser(req);
    const body = await readJson(req);
    const history = Array.isArray(body.messages) ? body.messages : [];
    const messages = history
      .filter((m) => m && (m.role === "user" || m.role === "assistant") && typeof m.content === "string")
      .slice(-20)
      .map((m) => ({ role: m.role, content: m.content.slice(0, 4000) }));
    if (!messages.length || messages[messages.length - 1].role !== "user") {
      return send(res, 400, { error: "Nothing to answer." });
    }

    const text = await openRouter({
      messages: [{ role: "system", content: `${SYSTEM_PROMPT}\n\n${contextNote(body.context, user)}` }, ...messages],
      user: user.sub,
    });
    return send(res, 200, parseModelReply(text));
  } catch (err) {
    const status = err.status || 500;
    if (status >= 500) console.error(err);
    return send(res, status, { error: err.message || "Server error." });
  }
}
