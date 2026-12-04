// Shared helpers for the yoo.bot API (files starting with "_" are not routes on Vercel).
import { createRemoteJWKSet, jwtVerify } from "jose";

const JWKS = createRemoteJWKSet(
  new URL("https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com"),
);

export function send(res, status, body) {
  res.statusCode = status;
  res.setHeader("Content-Type", "application/json; charset=utf-8");
  res.setHeader("Cache-Control", "no-store");
  res.end(JSON.stringify(body));
}

export async function readJson(req) {
  if (req.body && typeof req.body === "object") return req.body;
  const chunks = [];
  for await (const c of req) chunks.push(c);
  const raw = Buffer.concat(chunks).toString("utf8");
  return raw ? JSON.parse(raw) : {};
}

export function httpError(status, message) {
  return Object.assign(new Error(message), { status });
}

/** Checks the Firebase login token sent by the app. Returns the token's claims. */
export async function verifyUser(req) {
  const projectId = process.env.FIREBASE_PROJECT_ID;
  if (!projectId) throw httpError(500, "Server is missing FIREBASE_PROJECT_ID.");
  const header = req.headers.authorization || "";
  const token = header.startsWith("Bearer ") ? header.slice(7) : "";
  if (!token) throw httpError(401, "Please sign in.");
  try {
    const { payload } = await jwtVerify(token, JWKS, {
      issuer: `https://securetoken.google.com/${projectId}`,
      audience: projectId,
    });
    return payload;
  } catch {
    throw httpError(401, "Your login expired. Please sign in again.");
  }
}

/** One chat completion through OpenRouter. Returns the model's text. */
export async function openRouter({ model, messages, maxTokens = 400, temperature = 0.4, user }) {
  const key = process.env.OPENROUTER_API_KEY;
  if (!key) throw httpError(500, "Server is missing OPENROUTER_API_KEY.");
  const r = await fetch("https://openrouter.ai/api/v1/chat/completions", {
    method: "POST",
    headers: {
      Authorization: `Bearer ${key}`,
      "Content-Type": "application/json",
      "HTTP-Referer": "https://yoo.bot",
      "X-Title": "yoo.bot",
    },
    body: JSON.stringify({
      model: model || process.env.OPENROUTER_MODEL || "openrouter/auto",
      messages,
      temperature,
      max_tokens: maxTokens,
      user,
    }),
  });
  const data = await r.json().catch(() => ({}));
  if (!r.ok) {
    console.error("OpenRouter error", r.status, data?.error);
    throw httpError(502, "The AI service had a problem. Please try again.");
  }
  return data?.choices?.[0]?.message?.content ?? "";
}

/** Pulls the first JSON object out of a model reply (handles ```json fences). */
export function extractJson(text) {
  const cleaned = String(text || "").trim().replace(/^```(?:json)?\s*/i, "").replace(/```$/, "").trim();
  const start = cleaned.indexOf("{");
  const end = cleaned.lastIndexOf("}");
  if (start !== -1 && end > start) {
    try {
      return { obj: JSON.parse(cleaned.slice(start, end + 1)), cleaned };
    } catch { /* fall through */ }
  }
  return { obj: null, cleaned };
}

/** "Address the user as sir." etc. */
export function addressNote(ctx, user) {
  const a = String(ctx?.address || "").toLowerCase();
  if (a === "sir" || a === "madam") {
    return `Address the user respectfully as "${a}" (for example "Sure ${a}," or "Done, ${a}."). Use it naturally, not in every sentence.`;
  }
  return user?.name ? `The user's name is ${user.name}. Use their first name now and then.` : "";
}

export function contextNote(ctx, user) {
  return [
    `Context: local time ${ctx?.now || new Date().toISOString()}, timezone ${ctx?.timezone || "unknown"}, locale ${ctx?.locale || "unknown"}.`,
    addressNote(ctx, user),
  ].filter(Boolean).join("\n");
}
