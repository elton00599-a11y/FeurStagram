---
name: reels-video
description: Create short animated MP4 videos (Instagram Reels / stories 9:16, square or landscape) in the FeurStagram brand style with Remotion. Use when the user asks to make, render or generate a video, reel, story, clip, promo or announcement video (e.g. "video yarat", "reels hazırla", "make a promo video for the release").
---

# Reels video (Remotion)

A ready Remotion project lives in `template/` next to this file. Videos are described by a JSON props file. No React code needs to change for normal requests.

## Steps

1. **Install once per session** (fast, ~15 s):
   ```sh
   cd .claude/skills/reels-video/template && npm install --no-audit --no-fund
   ```
2. **Write a props JSON** in the scratchpad (not in the repo), based on what the user asked. Write the text in the user's language. Keep headlines short (2–6 words); body text is one line.
3. **Put images or music** the user supplied into `template/public/` (or use an `https://` URL), then reference them by file name. Remove the copies afterwards so they are not committed.
4. **Render**:
   ```sh
   node .claude/skills/reels-video/template/render.mjs <props.json> <out.mp4>
   ```
   About 3 s of wall time per 1 s of video. "Detected differing memory amounts" warnings are harmless.
5. **Check before sending**: extract 2–3 frames with ffmpeg and look at them:
   ```sh
   ffmpeg -loglevel error -y -ss 1.5 -i out.mp4 -frames:v 1 -vf scale=360:-1 frame.png
   ```
6. Put the final MP4 inside the working directory, for example `template/out/` (gitignored), and send it with SendUserFile so the user can play it on their phone.

## Props format

```json
{
  "theme": "dark",
  "format": "reel",
  "progress": true,
  "music": "track.mp3",
  "scenes": [
    {"type": "title", "title": "Big headline", "seconds": 3},
    {"type": "text",  "title": "Headline", "text": "One supporting line.", "seconds": 3.5},
    {"type": "image", "image": "shot.png", "title": "Caption", "text": "Detail", "seconds": 3},
    {"type": "logo",  "text": "Open source · Android", "seconds": 3}
  ]
}
```

| Field | Values | Default |
| --- | --- | --- |
| `theme` | `dark` (ink background) or `light` (paper background) | `dark` |
| `format` | `reel` 1080×1920, `square` 1080×1080, `landscape` 1920×1080 | `reel` |
| `fps` | frames per second | 30 |
| `progress` | story-style progress bars at the top | `true` |
| `music` | audio file in `public/` or URL (optional) | none |
| `scenes[].type` | `title`, `text`, `image`, `logo` (brand outro) | — |
| `scenes[].seconds` | scene length | 3 |

Video length = the sum of `seconds`. A good reel is 6–20 s and ends with a `logo` scene.

## Brand rules (from design/guidelines/brand-guidelines.md)

- Colours: ink `#050505`, paper `#F7F7F7`, plus the grey scale. These are already set in `src/Reel.tsx`. Use one tone per logo.
- Font: Inter (headlines 900, body 400). The fonts and the paper logo SVGs are copied into `template/public/` from `design/`.
- Write the name as **FeurStagram**.
- Screenshots: use the cleaned images in `docs/assets/img/` (`after.png`, `blocked-surfaces.png`, `unlock-timer.png`). Never use screenshots that show other people's private data.

## Changing the look

New scene types or animations go in `template/src/Reel.tsx` (the `SceneView` component). After an edit, run `npx tsc` in `template/` to typecheck, then render a short test.

## Browser

`render.mjs` uses the preinstalled headless Chrome at `/opt/pw-browsers/...` when it exists, or `$REMOTION_BROWSER`. Otherwise Remotion downloads its own browser.
