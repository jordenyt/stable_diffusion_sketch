# Stable Diffusion Sketch [![Version](https://img.shields.io/badge/Version-2.0.0-blue)](https://github.com/jordenyt/stable_diffusion_sketch/releases/latest)

Sketch on your Android phone or tablet and turn your drawing into an AI image. The app talks to [ComfyUI](https://github.com/comfyanonymous/ComfyUI) through the [ComfyUI Restful API Gateway](https://github.com/jordenyt/ComfyuiGW), so any ComfyUI workflow published by the gateway is available right inside the app.

**[Download Latest APK](https://github.com/jordenyt/stable_diffusion_sketch/releases/latest)**

## What's New in v2.0.0

- **Material 3 UI/UX revamp** — cohesive **Studio Slate, Electric Indigo & Warm Amber** DayNight theme with an always-dark creative studio workspace for drawing and viewing
- **Custom brand mark, hero art & adaptive app icon** — redesigned launcher icon (including Android 13+ monochrome themed icon support), art-backed **New Sketch** / **Generate** hero cards, and an empty-gallery illustration
- **Phone & tablet layouts** — responsive portrait and landscape designs with a left action rail on landscape/tablets, adaptive gallery grid columns, and a centered readable-width Settings layout
- **Dedicated Settings screen** — replaces the nested popup menu with grouped cards showing live values, inline **Free VRAM / Start / Stop** service controls, and a compact **ComfyUI Mode Overrides** dropdown
- **Modern Generate & Diffuse bottom sheet** — draggable Material 3 sheet with inline **AI Prompt** / **Stop** controls, collapsible negative prompt, compact mode filter chips (`All`, `txt2img`, `img2img`, `Inpaint`), exposed workflow dropdown, aspect ratio chips, and a discrete batch-count slider
- **Full-bleed Drawing Studio** — edge-to-edge canvas with cutout-safe frosted floating pills, explicit Brush/Eraser/Eyedropper tools, a collapsible **Brush Settings** popover with live preview, and long-press to clear the reference image
- **Polished Result Viewer** — tap-to-hide floating overlays, **Generation Info** dialog, `Save` → `Saved` state indicator, chevron batch navigation, and a dark progress card with a **Cancel** button

## Key Features

- 🎨 **Draw with precision** — full-bleed canvas with adjustable brush size and softness, live brush preview, color picker with alpha, eyedropper, eraser, undo/redo, and pinch zoom & pan
- 🖼️ **Four ways in** — blank canvas, text-to-image, image from gallery, camera capture, or share an image into the app from any other app
- ✨ **AI generation** — text-to-image, image-to-image (sketch), inpainting, reference-guided generation, upscaling, and video powered by workflows published by ComfyuiGW
- 🧠 **AI Prompt** — run a text or vision workflow (caption / prompt enhancer) from the gateway to expand or rewrite your prompt
- 📎 **Reference image & smart tools** — attach a reference image in the dock (long-press to remove), phrase autocompletion, per-mode **Parameters** override chips with a searchable LoRA picker, aspect ratios (`1:1`, `3:4`, `4:3`, `16:9`, `9:16`), and batch count `1–10`
- 📈 **Live status & background progress** — gateway connection status pill on the Home screen, foreground notification with node progress and queue position, and scoped per-job cancellation
- 🗂️ **Project gallery** — responsive card grid grouping iterations as projects with stack badges, long-press to delete, and EXIF metadata written to exported JPEGs
- ⚙️ **Settings & backup** — gateway URL, backend service commands, default aspect ratio, max batch size, canvas max size, prompt prefix & postfix, default negative prompt, auto-complete phrases, per-mode JSON overrides, and JSON import/export

## Screenshots

| Home | Drawing Studio | Generate Sheet |
|------|----------------|----------------|
| <img src="docs/screenshots/01_main.png" width="260"> | <img src="docs/screenshots/02_drawing.png" width="260"> | <img src="docs/screenshots/03_generate_dialog.png" width="260"> |

| Result Viewer | Settings | AI Prompt |
|---------------|----------|-----------|
| <img src="docs/screenshots/04_result.png" width="260"> | <img src="docs/screenshots/05_settings.png" width="260"> | <img src="docs/screenshots/06_ai_prompt.png" width="260"> |

## Prerequisites

1. [ComfyUI](https://github.com/comfyanonymous/ComfyUI) running on a server
2. [ComfyUI Restful API Gateway](https://github.com/jordenyt/ComfyuiGW) (ComfyuiGW) running on the same server, with the workflows you want to use published
3. Android 8.0 (API 26) or newer (phones and tablets, portrait and landscape)

The app only talks to ComfyUI through the gateway.

## Setup Guide

1. **Start the gateway** — launch ComfyuiGW on your server; it listens on port `5000` by default and exposes the API used by the app
2. **Install the app** — download and install the APK on your Android phone or tablet
3. **Configure the connection** — tap the **Gateway Status Pill** or the **Settings** icon in the top right → **ComfyUI Gateway Address**, and enter your gateway URL (for example `http://192.168.1.101:5000`)
   - Local network: use the server's LAN IP
   - Remote access: forward the port on your router and use your public address or DDNS name
   - The address must be `http://host` or `http://host:port`
4. **Verify the connection** — open `http://[serverIP]:[port]/docs` in a browser to confirm the gateway responds, and return to the app to see the Home status pill turn green (**Connected**)
5. **Start creating** — tap **New Sketch** to draw on a blank canvas, **Generate** for text-to-image, or import an image via **Gallery** / **Camera**

## How It Works

The app does not embed any Stable Diffusion backend. It fetches published **modes** from the gateway, fills the mode's fields with your prompt, drawing, and settings, and submits the job:

| Step | Gateway endpoint | Purpose |
|------|------------------|---------|
| Mode list | `GET /mode_config` | Modes with their title, top-level `type`, optional `default`, and `fields` |
| LoRA list | `GET /loras` | Searchable LoRA picker inside the **Parameters** override dialog |
| Submit | `POST /comfyui_workflow` | Returns a `job_id` |
| Status | `GET /comfyui_status?job_id=…` | Progress, current node, and queue position |
| Images | `GET /comfyui_result?job_id=…` | Generated images |
| Text | `GET /comfyui_text?job_id=…` | Caption / prompt-enhancer result |
| Cancel | `POST /comfyui_cancel/{job_id}` | Cancel one running job |
| AI tools | `GET /api/workflows` | Text-producing workflows for **AI Prompt** |
| Service | `GET /start_comfyui`, `/stop_comfyui`, `/comfyui_free` | Backend control from Settings |

Modes are grouped by type — `txt2img`, `img2img`, and `inpainting` — and the **Workflow / SD Mode** dropdown in the **Diffuse Sketch** sheet filters by the selected category chip. Every mode maps to a ComfyUI workflow with a `fields` map; the app substitutes the placeholders below before sending the job.

## Configuration Levels

Parameters can be set at multiple levels for flexible workflow control:

| Level | Location | Description |
|-------|----------|-------------|
| Workflow | ComfyUI `.json` | Static parameters (models, VAEs, etc.) |
| Server | `mode.config.json` | Server-wide defaults per mode |
| App Defaults | **Settings** | Device-specific defaults |
| Mode Override | **Settings → ComfyUI Mode Overrides** | Per-mode JSON override picked from the dropdown |
| Runtime Override | **Generate / Diffuse → Parameters** | Per-run typed override chips (only parameters valid for the selected mode, with a filterable LoRA picker) |

### Key Parameters

| Parameter | Description | App | Mode | Runtime |
|-----------|-------------|-----|------|---------|
| `$background` | Clean raw canvas background | | ✓ | |
| `$sketch` | Composited background + painted strokes | | ✓ | |
| `$mask` | Inpaint mask derived from painted strokes | | ✓ | |
| `$reference` | Attached reference image | | ✓ | |
| `$size` | Output image long side (`sdSize`) | | ✓ | ✓ |
| `$width` | Output width (derived from `sdSize`) | | ✓ | ✓ |
| `$height` | Output height (derived from `sdSize`) | | ✓ | ✓ |
| `$batchSize` | Outputs per run | ✓ | | |
| `$positive` | Positive prompt | | | |
| `$negative` | Negative prompt | ✓ | | |
| `$steps`, `$cfg`, `$denoise`, `$maskBlur`, `$<param>` | Resolved generically from `default` / override JSON (omitted if unset) | | ✓ | ✓ |

Using `$sketch` in a mode's `fields` automatically enables mask-boundary dilation during inpainting so painted strokes blend cleanly without halos. Expand **Parameters** in the Generate / Diffuse sheet to override any parameter or literal field (including LoRAs) for the selected mode without cluttering the prompt text.

For complete configuration details, see the [ComfyuiGW documentation](https://github.com/jordenyt/ComfyuiGW).

## Building from Source

```bash
git clone https://github.com/jordenyt/stable_diffusion_sketch.git
cd stable_diffusion_sketch
./gradlew assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`. Set your Android SDK location in `local.properties` (`sdk.dir=...`) before building.

## Permissions

| Permission | Used for |
|------------|----------|
| `INTERNET` / `ACCESS_NETWORK_STATE` | Talking to the gateway |
| `ACCESS_LOCAL_NETWORK` | Connecting to a LAN gateway (e.g. `192.168.x.x`) on Android 17+ |
| `CAMERA` | Capturing input images from the camera |
| `READ_EXTERNAL_STORAGE` / `WRITE_EXTERNAL_STORAGE` | Opening images and saving results |
| `POST_NOTIFICATIONS` | Generation progress notifications |

## License

This project is licensed under the [GNU General Public License v3.0](https://github.com/jordenyt/stable_diffusion_sketch/blob/main/LICENSE).
