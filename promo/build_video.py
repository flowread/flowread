# -*- coding: utf-8 -*-
"""Compose the FlowRead vertical promo (1080x1920, 30fps) with ffmpeg."""
import os
import subprocess
import sys

ROOT = os.path.dirname(os.path.abspath(__file__))
FF = r"D:\soft\ShareX\ffmpeg.exe"
A = os.path.join(ROOT, "assets")
RAW = os.path.join(ROOT, "raw")
BUILD = os.path.join(ROOT, "build")
os.makedirs(BUILD, exist_ok=True)

W, H = 1080, 1920
PX, PY, PW, PH = 189, 352, 702, 1521
XF = 0.4

SCENES = [
    dict(kind="intro", dur=3.8),
    dict(src="clipA.mp4", ss=0.4, dur=4.0, cap="cap_list.png", zoom=1.03),
    dict(src="clipB2.mp4", ss=2.2, dur=3.8, cap="cap_speak.png", zoom=1.05),
    dict(src="clipB2.mp4", ss=6.0, dur=3.8, cap="cap_listen.png", zoom=1.05),
    dict(src="clipS.mp4", ss=9.9, dur=4.4, cap="cap_score.png", zoom=1.05),
    dict(src="clipF.mp4", ss=3.0, dur=3.2, cap="cap_done.png", zoom=1.05),
    dict(src="clipD2.mp4", ss=1.6, dur=5.4, cap="cap_stats.png", zoom=1.03),
    dict(src="clipD2.mp4", ss=7.6, dur=3.4, cap="cap_calendar.png", zoom=1.03),
    dict(kind="outro", dur=3.2),
]


def run(args, tag):
    p = subprocess.run(args, capture_output=True, text=True)
    if p.returncode != 0:
        print("FAIL", tag)
        print(" ".join(args))
        print(p.stderr[-4000:])
        sys.exit(1)
    return p


def render_plain(scene, idx, out):
    d = scene["dur"]
    text = os.path.join(A, "intro_text.png" if scene["kind"] == "intro" else "outro_text.png")
    st = 0.35 if scene["kind"] == "intro" else 0.2
    rise = 10 if scene["kind"] == "intro" else 7
    fc = (
        f"[1:v]format=rgba,fade=t=in:st={st}:d=0.55:alpha=1[t];"
        f"[0:v][t]overlay=0:'{rise}-{rise}*min(1,t/2.5)':format=auto,format=yuv420p[v]"
    )
    args = [
        FF, "-y", "-hide_banner", "-loglevel", "error",
        "-loop", "1", "-framerate", "30", "-t", str(d), "-i", os.path.join(A, "bg.png"),
        "-loop", "1", "-framerate", "30", "-t", str(d), "-i", text,
        "-filter_complex", fc, "-map", "[v]",
        "-r", "30", "-t", str(d),
        "-c:v", "libx264", "-preset", "medium", "-crf", "18", "-pix_fmt", "yuv420p",
        out,
    ]
    run(args, f"scene{idx}")


def render_phone(scene, idx, out):
    d = scene["dur"]
    frames = int(round(d * 30))
    z = scene["zoom"]
    zexpr = f"min({z},1+{z - 1}*on/{frames})"
    fc = (
        f"[1:v]fps=30,scale={PW}:{PH}:force_original_aspect_ratio=disable,setsar=1,"
        f"zoompan=z='{zexpr}':x='iw/2-(iw/zoom/2)':y='ih/2-(ih/zoom/2)':d=1:s={PW}x{PH}:fps=30,"
        f"format=rgba[scrn];"
        f"[5:v]format=gray[mk];"
        f"[scrn][mk]alphamerge[scr];"
        f"[0:v][scr]overlay={PX}:{PY}:format=auto[b1];"
        f"[b1][2:v]overlay=0:0[b2];"
        f"[b2][3:v]overlay=0:20[b3];"
        f"[4:v]format=rgba,fade=t=in:st=0.4:d=0.3:alpha=1[cap];"
        f"[b3][cap]overlay=(W-w)/2:196,format=yuv420p[v]"
    )
    args = [
        FF, "-y", "-hide_banner", "-loglevel", "error",
        "-loop", "1", "-framerate", "30", "-t", str(d), "-i", os.path.join(A, "bg.png"),
        "-ss", str(scene["ss"]), "-t", str(d), "-i", os.path.join(RAW, scene["src"]),
        "-loop", "1", "-framerate", "30", "-t", str(d), "-i", os.path.join(A, "phone_frame.png"),
        "-loop", "1", "-framerate", "30", "-t", str(d), "-i", os.path.join(A, "topbar.png"),
        "-loop", "1", "-framerate", "30", "-t", str(d), "-i", os.path.join(A, scene["cap"]),
        "-loop", "1", "-framerate", "30", "-t", str(d), "-i", os.path.join(A, "phone_mask.png"),
        "-filter_complex", fc, "-map", "[v]",
        "-r", "30", "-t", str(d),
        "-c:v", "libx264", "-preset", "medium", "-crf", "18", "-pix_fmt", "yuv420p",
        out,
    ]
    run(args, f"scene{idx}")


def compose():
    segs = []
    for i, sc in enumerate(SCENES, 1):
        out = os.path.join(BUILD, f"seg{i}.mp4")
        if sc.get("kind"):
            render_plain(sc, i, out)
        else:
            render_phone(sc, i, out)
        segs.append(out)
        print(f"seg{i} ok", flush=True)

    # xfade chain
    inputs = []
    for s in segs:
        inputs += ["-i", s]
    parts = []
    prev = "[0:v]"
    off = 0.0
    for k in range(1, len(segs)):
        off += SCENES[k - 1]["dur"] - XF
        outlbl = f"[x{k}]"
        parts.append(
            f"{prev}[{k}:v]xfade=transition=fade:duration={XF}:offset={off:.3f}{outlbl}"
        )
        prev = outlbl
    fc = ";".join(parts) + f";{prev}format=yuv420p[v]"
    base = os.path.join(BUILD, "base.mp4")
    args = [FF, "-y", "-hide_banner", "-loglevel", "error"] + inputs + [
        "-filter_complex", fc, "-map", "[v]",
        "-r", "30", "-c:v", "libx264", "-preset", "medium", "-crf", "18",
        "-pix_fmt", "yuv420p", base,
    ]
    run(args, "xfade")
    print("base ok", flush=True)

    total = sum(s["dur"] for s in SCENES) - XF * (len(SCENES) - 1)
    print("total", total)

    # audio
    vo_delays = [300, 5200, 9100, 13500, 19400, 28500]
    vo = [os.path.join(ROOT, "vo", f"vo{i}.mp3") for i in range(1, 7)]
    music = os.path.join(ROOT, "vo", "music.wav")
    ainputs = []
    for f in vo:
        ainputs += ["-i", f]
    ainputs += ["-i", music]
    af = []
    for i, dly in enumerate(vo_delays):
        af.append(
            f"[{i}:a]aresample=48000,aformat=channel_layouts=stereo,"
            f"afade=t=in:d=0.03,areverse,afade=t=in:d=0.05,areverse,"
            f"adelay={dly}:all=1,volume=1.0[a{i}]"
        )
    af.append(f"[6:a]aresample=48000,aformat=channel_layouts=stereo,volume=0.30[am]")
    mix_in = "".join(f"[a{i}]" for i in range(6)) + "[am]"
    af.append(
        f"{mix_in}amix=inputs=7:normalize=0:duration=longest,alimiter=limit=0.95,"
        f"atrim=0:{total:.3f}[a]"
    )
    audio = os.path.join(BUILD, "audio.m4a")
    args = [FF, "-y", "-hide_banner", "-loglevel", "error"] + ainputs + [
        "-filter_complex", ";".join(af), "-map", "[a]",
        "-c:a", "aac", "-b:a", "192k", "-ar", "48000", "-ac", "2", audio,
    ]
    run(args, "audio")
    print("audio ok", flush=True)

    final = os.path.join(ROOT, "flowread-promo.mp4")
    args = [
        FF, "-y", "-hide_banner", "-loglevel", "error",
        "-i", base, "-i", audio,
        "-map", "0:v", "-map", "1:a",
        "-c:v", "copy", "-c:a", "copy", "-shortest", "-movflags", "+faststart",
        final,
    ]
    run(args, "mux")
    print("final ok", final)


if __name__ == "__main__":
    compose()
