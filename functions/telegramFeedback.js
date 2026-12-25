/**
 * NESIX Server-Side Cloud Function Reference — Telegram Bot Feedback Relay
 *
 * Security Invariant:
 *   NEVER embed the Telegram Bot Token or Admin Chat ID inside the Android APK.
 *   Deploy this Cloud Function with Firebase Secret Manager:
 *     firebase functions:secrets:set TELEGRAM_BOT_TOKEN
 *     firebase functions:secrets:set TELEGRAM_ADMIN_CHAT_ID
 *
 * Flow:
 *   1. Authenticated Android client writes a validated document to `/feedback/{feedbackId}` with `status: "submitted"`.
 *   2. This trigger fires server-side, sanitizes fields, forwards to Telegram Bot API, and updates `status: "received"`.
 */

const { onDocumentCreated } = require("firebase-functions/v2/firestore");
const { defineSecret } = require("firebase-functions/params");
const admin = require("firebase-admin");

if (!admin.apps.length) admin.initializeApp();

const TELEGRAM_BOT_TOKEN = defineSecret("TELEGRAM_BOT_TOKEN");
const TELEGRAM_ADMIN_CHAT_ID = defineSecret("TELEGRAM_ADMIN_CHAT_ID");

exports.forwardFeedbackToTelegram = onDocumentCreated(
  {
    document: "feedback/{feedbackId}",
    database: "ai-studio-android-nesix-6f789111-014c-467f-a6c5-973ec35e6ca3",
    secrets: [TELEGRAM_BOT_TOKEN, TELEGRAM_ADMIN_CHAT_ID],
  },
  async (event) => {
    const snap = event.data;
    if (!snap) return;

    const data = snap.data();
    const token = TELEGRAM_BOT_TOKEN.value();
    const chatId = TELEGRAM_ADMIN_CHAT_ID.value();
    if (!token || !chatId) return;

    const text = [
      `NESIX Feedback (${String(data.category || "other").toUpperCase()})`,
      `ID: ${event.params.feedbackId}`,
      `Subject: ${String(data.subject || "").slice(0, 120)}`,
      `App: v${data.appVersion || "1.0"} | Android: ${data.androidVersion || "N/A"}`,
      data.deviceModel ? `Device: ${String(data.deviceModel).slice(0, 80)}` : null,
      "",
      String(data.description || "").slice(0, 1500),
    ]
      .filter((line) => line !== null)
      .join("\n");

    const response = await fetch(`https://api.telegram.org/bot${token}/sendMessage`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ chat_id: chatId, text }),
    });

    if (response.ok) {
      await snap.ref.update({
        status: "received",
        updatedAt: admin.firestore.FieldValue.serverTimestamp(),
      });
    }
  }
);
