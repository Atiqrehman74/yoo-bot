export default function handler(req, res) {
  res.setHeader("Content-Type", "application/json");
  res.end(JSON.stringify({
    ok: true,
    openrouter: Boolean(process.env.OPENROUTER_API_KEY),
    firebaseProject: Boolean(process.env.FIREBASE_PROJECT_ID),
  }));
}
