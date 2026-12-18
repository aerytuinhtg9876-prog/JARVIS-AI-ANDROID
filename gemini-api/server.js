require("dotenv").config();
const express = require("express");
const path = require("path");
const { GoogleGenAI } = require("@google/genai");

const app = express();
const PORT = Number(process.env.PORT || 3000);
const MODEL = process.env.GEMINI_MODEL || "gemini-2.5-flash";

app.use(express.json({ limit: "32kb" }));
app.use(express.static(path.join(__dirname, ".."), {
  dotfiles: "ignore",
  index: "index.html"
}));

app.get("/api/health", (_req, res) => {
  res.json({ ok: true, configured: Boolean(process.env.GEMINI_API_KEY), model: MODEL });
});

app.post("/api/chat", async (req, res) => {
  try {
    const message = typeof req.body?.message === "string" ? req.body.message.trim() : "";
    if (!message) return res.status(400).json({ error: "Message is required." });
    if (message.length > 6000) return res.status(413).json({ error: "Message is too long (maximum 6000 characters)." });
    if (!process.env.GEMINI_API_KEY) {
      return res.status(503).json({ error: "Server is missing GEMINI_API_KEY. Add it to gemini-api/.env." });
    }

    const ai = new GoogleGenAI({ apiKey: process.env.GEMINI_API_KEY });
    const result = await ai.models.generateContent({
      model: MODEL,
      contents: message,
      config: {
        systemInstruction: "You are JARVIS, a helpful, capable personal AI assistant. Reply naturally and clearly. The user may speak Hindi, Hinglish, or English; reply in the same language as the user. Be concise unless more detail is requested. Never claim you performed an external action unless a connected tool actually did it."
      }
    });
    const reply = result.text || "I could not produce a response. Please try again.";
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
