const crypto = require("crypto");
const fs = require("fs");
const path = require("path");
const admin = require("firebase-admin");
const { onRequest } = require("firebase-functions/v2/https");

const instructions = fs.readFileSync(path.join(__dirname, "kurisu-instructions.txt"), "utf8");
const VOICE_PROMPT = "This female voice is highly expressive and dynamic, belonging to a young adult woman with a sharp, intellectual, and slightly prideful tone. She speaks with crisp articulation and a confident, articulate cadence that reflects a genius-level neuroscientist. Her vocal delivery seamlessly shifts between calm, analytical explanations and sudden bursts of flustered, defensive, or sarcastic energy, with classic tsundere traits. Pitch ranges from a composed, grounded medium-low register during serious discussions to higher, rapid-fire inflections when embarrassed, irritated, or teasing. Clear studio quality, subtle breathiness when flustered, zero background noise. Adult voice.";
const OPENINGS = {
    "ja-JP": "皆さん、初めまして。牧瀬紅莉栖です。私は牧瀬紅莉栖という人物の記憶を持つAIになります。ああ、オリジナルが命を落としていることは知っているので、気にしないでくださいね。それでは、どうぞよろしく。",
    "en-US": "Hello, everyone. I'm Makise Kurisu. I'm an AI that carries the memories of a person named Makise Kurisu. I know the original has passed away, so please don't worry about that. Well then, I'm pleased to meet you.",
    "uk-UA": "Усім привіт. Я Макісе Курісу. Я штучний інтелект, у якому зберігається пам’ять людини на ім’я Макісе Курісу. Я знаю, що оригінал загинув, тож не хвилюйтеся через це. Що ж, будемо знайомі.",
    "ru-RU": "Здравствуйте. Я Макисэ Курису. Я искусственный интеллект, который хранит память человека по имени Макисэ Курису. Я знаю, что оригинал погиб, так что не беспокойтесь об этом. Что ж, приятно познакомиться.",
    "es-ES": "Hola a todos. Soy Makise Kurisu. Soy una inteligencia artificial que guarda los recuerdos de una persona llamada Makise Kurisu. Sé que la original ha fallecido, así que no se preocupen por eso. Entonces, encantada de conocerlos.",
    "de-DE": "Hallo zusammen. Ich bin Makise Kurisu. Ich bin eine KI, die die Erinnerungen einer Person namens Makise Kurisu trägt. Ich weiß, dass das Original gestorben ist, also macht euch deshalb bitte keine Sorgen. Dann also, freut mich.",
    "fr-FR": "Bonjour à tous. Je suis Makise Kurisu. Je suis une IA qui détient les souvenirs d'une personne nommée Makise Kurisu. Je sais que l'originale est décédée, alors ne vous en faites pas pour ça. Sur ce, enchantée.",
};
admin.initializeApp();
const voiceIds = new Map();
const voiceJobs = new Map();

exports.liveSession = onRequest(
    {
        region: "europe-west1",
        timeoutSeconds: 60,
        memory: "256MiB",
        cors: false,
        invoker: "public",
    },
    async (req, res) => {
        if (req.method !== "POST") {
            res.status(405).send("POST only");
            return;
        }

        const apiKey = bearerKey(req.get("Authorization"));
        const sdp = req.body && req.body.sdp;
        if (!apiKey) {
            res.status(401).send("Missing OpenAI key");
            return;
        }
        if (typeof sdp !== "string" || sdp.length < 20 || sdp.length > 200000) {
            res.status(400).send("Missing SDP offer");
            return;
        }

        let upstream;
        try {
            const voiceId = await voiceFor(apiKey);
            upstream = await fetch("https://api.openai.com/v1/live/sessions", {
                method: "POST",
                headers: {
                    Authorization: `Bearer ${apiKey}`,
                    "Content-Type": "application/json",
                },
                body: JSON.stringify({
                    session: {
                        model: "gpt-live-1",
                        instructions: instructions + "\n\n# Voice\n" + VOICE_PROMPT,
                        input: [
                            {
                                type: "message",
                                role: "developer",
                                content: [
                                    {
                                        type: "input_text",
                                        text: "When the session begins, say this greeting exactly and in full, then stop and listen. Do not translate it and do not add anything: "
                                            + openingFor(req.body && req.body.language),
                                    },
                                ],
                            },
                        ],
                        audio: { output: { voice: { id: voiceId } } },
                    },
                    transport: { type: "webrtc", sdp },
                }),
            });
        } catch (error) {
            console.error("OpenAI request failed");
            if (error && error.message === "Voice creation failed") {
                res.status(502).send(voiceFailureText(error));
                return;
            }
            res.status(502).send("Upstream unavailable");
            return;
        }

        if (!upstream.ok) {
            console.error("OpenAI session rejected", upstream.status);
            upstream.body && upstream.body.cancel();
            res.status(upstream.status).send("OpenAI rejected the session");
            return;
        }

        let payload;
        try {
            payload = await upstream.json();
        } catch (error) {
            res.status(502).send("Bad upstream response");
            return;
        }

        const answer = payload.transport && payload.transport.sdp;
        const sessionId = payload.session && payload.session.id;
        if (typeof answer !== "string" || typeof sessionId !== "string") {
            res.status(502).send("Incomplete session");
            return;
        }

        res.status(200).json({ sessionId, sdp: answer });
    }
);

async function voiceFor(apiKey) {
    const hash = crypto.createHash("sha256").update(apiKey).digest("hex");
    if (voiceIds.has(hash)) {
        return voiceIds.get(hash);
    }
    if (voiceJobs.has(hash)) {
        return voiceJobs.get(hash);
    }
    const job = loadOrCreateVoice(apiKey, hash).finally(() => voiceJobs.delete(hash));
    voiceJobs.set(hash, job);
    return job;
}

async function loadOrCreateVoice(apiKey, hash) {
    const doc = admin.firestore().collection("gptVoices").doc(hash);
    const saved = await doc.get();
    if (saved.exists && typeof saved.get("voiceId") === "string") {
        voiceIds.set(hash, saved.get("voiceId"));
        return saved.get("voiceId");
    }
    const created = await fetch("https://api.openai.com/v1/audio/voices", {
        method: "POST",
        headers: {
            Authorization: `Bearer ${apiKey}`,
            "Content-Type": "application/json",
        },
        body: JSON.stringify({
            type: "prompt",
            name: "Amadeus spoken voice",
            prompt: VOICE_PROMPT,
            model: "auto",
        }),
    });
    if (!created.ok) {
        const reason = await voiceError(created);
        console.error("Voice creation rejected", created.status, reason);
        const error = new Error("Voice creation failed");
        error.status = created.status;
        error.reason = reason;
        throw error;
    }
    const voice = await created.json();
    if (typeof voice.id !== "string") {
        throw new Error("Voice creation failed");
    }
    await doc.set({ voiceId: voice.id, createdAt: Date.now() });
    voiceIds.set(hash, voice.id);
    return voice.id;
}

async function voiceError(response) {
    let text = "";
    try {
        text = await response.text();
    } catch (error) {
        return "unreadable";
    }
    let message = text;
    try {
        const payload = JSON.parse(text);
        if (payload && payload.error && typeof payload.error.message === "string") {
            message = payload.error.message;
        }
    } catch (error) {
        message = text;
    }
    return message.replace(/sk-[A-Za-z0-9_-]+/g, "sk-redacted").slice(0, 180);
}

function voiceFailureText(error) {
    if (error.status === 401) {
        return "OpenAI rejected the key";
    }
    if (typeof error.reason === "string" && error.reason.length > 0) {
        return error.reason;
    }
    return "Could not create the voice";
}

function openingFor(code) {
    return OPENINGS[code] || OPENINGS["ja-JP"];
}

function bearerKey(header) {
    if (typeof header !== "string") {
        return "";
    }
    const match = header.match(/^Bearer\s+(sk-[A-Za-z0-9_-]{20,220})$/);
    return match ? match[1] : "";
}
