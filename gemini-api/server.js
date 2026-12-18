require("dotenv").config();
const express = require("express");
const path = require("path");
const { GoogleGenAI } = require("@google/genai");

const app = express();
const PORT = Number(process.env.PORT || 3000);
const MODEL = process.env.GEMINI_MODEL || "gemini-3.8-flash";
let runtimeApiKey = "";

app.use(express.json({ limit: "32kb" }));
app.use((req, res, next) => {
  res.setHeader("Access-Control-Allow-Origin", "*");
  res.setHeader("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
  res.setHeader("Access-Control-Allow-Headers", "Content-Type");
  if (req.method === "OPTIONS") return res.sendStatus(204);
  next();
});
app.use(express.static(path.join(__dirname, ".."), {
  dotfiles: "ignore",
  index: "index.html"
}));

app.get("/api/health", (_req, res) => {
  res.json({ ok: true, configured: Boolean(runtimeApiKey || process.env.GEMINI_API_KEY), model: MODEL });
});

app.post("/api/config", (req, res) => {
  const apiKey = typeof req.body?.apiKey === "string" ? req.body.apiKey.trim() : "";
  if (!apiKey || apiKey.length < 20 || apiKey.length > 300 || /\\s/.test(apiKey)) {
    return res.status(400).json({ error: "That API key does not look valid. Please check it and try again." });
  }
  runtimeApiKey = apiKey;
  console.log("Gemini API key configured in server memory (value hidden).");
  return res.json({ ok: true, configured: true });
});

app.post("/api/chat", async (req, res) => {
  try {
    const message = typeof req.body?.message === "string" ? req.body.message.trim() : "";
    if (!message) return res.status(400).json({ error: "Message is required." });
    if (message.length > 6000) return res.status(413).json({ error: "Message is too long (maximum 6000 characters)." });
    const activeApiKey = runtimeApiKey || process.env.GEMINI_API_KEY;
    if (!activeApiKey) {
      return res.status(503).json({ error: "Server is missing GEMINI_API_KEY. Add it to gemini-api/.env." });
    }

    const ai = new GoogleGenAI({ apiKey: activeApiKey });
    const interaction = await ai.interactions.create({
      model: MODEL,
      input: "You are JARVIS, a helpful personal AI assistant. Reply naturally in the same language as the user (Hindi, Hinglish, or English). Be concise unless more detail is requested. Never claim you performed an external action unless a connected tool actually did it.\\n\\nUser: " + message
    });
    const reply = interaction.output_text || "I could not produce a response. Please try again.";
    return res.json({ reply, model: MODEL });
  } catch (error) {
    console.error("Gemini request failed:", error?.message || error);
    return res.status(502).json({ error: "Gemini request failed. Check the API key, model access, quota, and server logs." });
  }
});

app.listen(PORT, () => {
  console.log(`JARVIS Gemini server running at http://localhost:${PORT}`);
  console.log(`Gemini model: ${MODEL}`);
});
