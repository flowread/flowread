// Minimal Edge TTS client using Node's built-in WebSocket (no dependencies).
// Usage: node tts.mjs <out.mp3> <voice> <rate> <text>
import crypto from "node:crypto";
import fs from "node:fs";

const [, , outPath, voice = "zh-CN-XiaoxiaoNeural", rate = "+0%", text = ""] = process.argv;
if (!outPath || !text) {
  console.error("usage: node tts.mjs <out.mp3> <voice> <rate> <text>");
  process.exit(2);
}

const TRUSTED = "6A5AA1D4EAFF4E9FB37E23D68491D6F4";
const CHROMIUM_VERSION = "130.0.2849.68";

function secMsGec() {
  let ticks = Math.floor(Date.now() / 1000) + 11644473600;
  ticks -= ticks % 300;
  const str = `${ticks * 10000000}${TRUSTED}`;
  return crypto.createHash("sha256").update(str, "ascii").digest("hex").toUpperCase();
}

const connectionId = crypto.randomUUID().replace(/-/g, "");
const requestId = crypto.randomUUID().replace(/-/g, "");
const url =
  "wss://speech.platform.bing.com/consumer/speech/synthesize/readaloud/edge/v1" +
  `?TrustedClientToken=${TRUSTED}&Sec-MS-GEC=${secMsGec()}&Sec-MS-GEC-Version=1-${CHROMIUM_VERSION}` +
  `&ConnectionId=${connectionId}`;

const xmlEscape = (s) =>
  s.replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;").replace(/"/g, "&quot;");

const ssml =
  `<speak version='1.0' xmlns='http://www.w3.org/2001/10/synthesis' xml:lang='zh-CN'>` +
  `<voice name='${voice}'><prosody pitch='+0Hz' rate='${rate}' volume='+0%'>` +
  xmlEscape(text) +
  `</prosody></voice></speak>`;

const out = fs.createWriteStream(outPath);
let gotAudio = false;

const ws = new WebSocket(url);

const timeout = setTimeout(() => {
  console.error("timeout");
  process.exit(1);
}, 60000);

ws.onopen = () => {
  const ts = new Date().toISOString();
  ws.send(
    `X-Timestamp:${ts}\r\nContent-Type:application/json; charset=utf-8\r\nPath:speech.config\r\n\r\n` +
      JSON.stringify({
        context: {
          synthesis: {
            audio: {
              metadataoptions: { sentenceBoundaryEnabled: "false", wordBoundaryEnabled: "false" },
              outputFormat: "audio-24khz-48kbitrate-mono-mp3",
            },
          },
        },
      }),
  );
  ws.send(
    `X-RequestId:${requestId}\r\nContent-Type:application/ssml+xml\r\nX-Timestamp:${ts}Z\r\nPath:ssml\r\n\r\n` + ssml,
  );
};

ws.onmessage = async (ev) => {
  if (typeof ev.data === "string") {
    if (ev.data.includes("Path:turn.end")) {
      out.end(() => {
        clearTimeout(timeout);
        if (!gotAudio) {
          console.error("no audio received");
          process.exit(1);
        }
        console.log(outPath);
        process.exit(0);
      });
    }
    return;
  }
  const buf = Buffer.from(await ev.data.arrayBuffer());
  const headerLen = buf.readUInt16BE(0);
  const header = buf.subarray(2, 2 + headerLen).toString("utf8");
  if (header.includes("Path:audio")) {
    gotAudio = true;
    out.write(buf.subarray(2 + headerLen));
  }
};

ws.onerror = (e) => {
  console.error("ws error", e.message ?? e);
  process.exit(1);
};
ws.onclose = (e) => {
  if (!gotAudio) {
    console.error("closed", e.code, e.reason);
    process.exit(1);
  }
};
