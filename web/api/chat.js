// yoo.bot brain: POST /api/chat
// The Android app sends the conversation + a Firebase ID token.
// We check the token, then ask the AI model through OpenRouter. The OpenRouter key never leaves the server.
//
// Vercel environment variables:
//   OPENROUTER_API_KEY   (required) your OpenRouter key
//   FIREBASE_PROJECT_ID  (required) your Firebase project id, used to check logins
//   OPENROUTER_MODEL     (optional) e.g. "anthropic/claude-sonnet-4.5"; default "openrouter/auto"
import { createRemoteJWKSet, jwtVerify } from "jose";

const JWKS = createRemoteJWKSet(
  new URL("https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com"),
);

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

Rules:
- Use the user's local date/time from the context to resolve words like "tomorrow" or "Friday".
- Never claim you booked, paid or sent something. For flights and hotels say you're opening the results so they can pick and book.
- If a request is unclear or risky, ask a short question with "action": null.
- Never invent phone numbers.`;

function send(res, status, body) {
  res.statusCode = status;
  res.setHeader("Content-Type", "application/json; charset=utf-8");
  res.setHeader("Cache-Control", "no-store");
  res.end(JSON.stringify(body));
}

async function readJson(req) {
  if (req.body && typeof req.body === "object") return req.body;
  const chunks = [];
  for await (const c of req) chunks.push(c);
  const raw = Buffer.concat(chunks).toString("utf8");
  return raw ? JSON.parse(raw) : {};
}

async function verifyUser(req) {
  const projectId = process.env.FIREBASE_PROJECT_ID;
  if (!projectId) throw Object.assign(new Error("Server is missing FIREBASE_PROJECT_ID."), { status: 500 });
  const header = req.headers.authorization || "";
  const token = header.startsWith("Bearer ") ? header.slice(7) : "";
  if (!token) throw Object.assign(new Error("Please sign in."), { status: 401 });
  try {
    const { payload } = await jwtVerify(token, JWKS, {
      issuer: `https://securetoken.google.com/${projectId}`,
      audience: projectId,
    });
    return payload;
  } catch {
    throw Object.assign(new Error("Your login expired. Please sign in again."), { status: 401 });
  }
}

function parseModelReply(text) {
  const cleaned = String(text || "").trim().replace(/^```(?:json)?\s*/i, "").replace(/```$/, "").trim();
  const start = cleaned.indexOf("{");
  const end = cleaned.lastIndexOf("}");
  if (start !== -1 && end > start) {
    try {
      const obj = JSON.parse(cleaned.slice(start, end + 1));
      const say = typeof obj.say === "string" ? obj.say : "";
      const action = obj.action && typeof obj.action === "object" && typeof obj.action.type === "string" ? obj.action : null;
      if (say || action) return { say, action };
    } catch { /* fall through */ }
  }
  return { say: cleaned.slice(0, 600), action: null };
}

export default async function handler(req, res) {
  if (req.method === "GET") return send(res, 200, { ok: true, service: "yoo.bot brain" });
  if (req.method !== "POST") return send(res, 405, { error: "Use POST." });

  try {
    const user = await verifyUser(req);
    const key = process.env.OPENROUTER_API_KEY;
    if (!key) return send(res, 500, { error: "Server is missing OPENROUTER_API_KEY." });

    const body = await readJson(req);
    const history = Array.isArray(body.messages) ? body.messages : [];
    const messages = history
      .filter((m) => m && (m.role === "user" || m.role === "assistant") && typeof m.content === "string")
      .slice(-20)
      .map((m) => ({ role: m.role, content: m.content.slice(0, 4000) }));
    if (!messages.length || messages[messages.length - 1].role !== "user") {
      return send(res, 400, { error: "Nothing to answer." });
    }

    const ctx = body.context || {};
    const contextNote = `Context: local time ${ctx.now || new Date().toISOString()}, timezone ${ctx.timezone || "unknown"}, locale ${ctx.locale || "unknown"}, user name ${user.name || "unknown"}.`;

    const r = await fetch("https://openrouter.ai/api/v1/chat/completions", {
      method: "POST",
      headers: {
        Authorization: `Bearer ${key}`,
        "Content-Type": "application/json",
        "HTTP-Referer": "https://yoo.bot",
        "X-Title": "yoo.bot",
      },
      body: JSON.stringify({
        model: process.env.OPENROUTER_MODEL || "openrouter/auto",
        messages: [{ role: "system", content: `${SYSTEM_PROMPT}\n\n${contextNote}` }, ...messages],
        temperature: 0.4,
        max_tokens: 400,
        user: user.sub,
      }),
    });
    const data = await r.json().catch(() => ({}));
    if (!r.ok) {
      console.error("OpenRouter error", r.status, data?.error);
      return send(res, 502, { error: "The AI service had a problem. Please try again." });
    }
    const text = data?.choices?.[0]?.message?.content ?? "";
    return send(res, 200, parseModelReply(text));
  } catch (err) {
    const status = err.status || 500;
    if (status >= 500) console.error(err);
    return send(res, status, { error: err.message || "Server error." });
  }
}
