# LocalCloud — Pure-Java HTTP/1.1 Server

A **zero-dependency HTTP/1.1 server built from scratch in Java 25** using raw `ServerSocket` TCP sockets and Virtual Threads. Started from the [CodeCrafters "Build Your Own HTTP Server"](https://app.codecrafters.io/courses/http-server/overview) challenge and expanded into a self-hosted Wi-Fi media streamer, file server, URL shortener/pastebin, and live system monitor.

---

## Features

- **HTTP/1.1 Core & Virtual Threads**
  - Raw byte-stream request/header/body parsing (binary-safe for images, PDFs, and media uploads)
  - Persistent `keep-alive` connections & `Connection: close` handling
  - `gzip` and `deflate` response compression
  - Concurrent connection handling powered by Java 25 Virtual Threads (`Executors.newVirtualThreadPerTaskExecutor()`)
- **Video & Audio Streaming (`206 Partial Content`)**
  - `Range: bytes=<start>-<end>` support with `RandomAccessFile` 64 KB chunked streaming
  - Supports seeking/scrubbing in mobile and desktop browsers without loading large files into RAM
- **Live "Now Playing" Server Tracker**
  - Real-time dashboard (`GET /now-playing`) showing every video or audio file currently being streamed on your Wi-Fi, client IP, and playback progress
- **Wi-Fi File Upload & Download**
  - Upload documents or media from any device on the same Wi-Fi (`POST /files/<name>`) and download/stream them (`GET /files/<name>`)
  - Path-traversal protection (`Path.normalize()` + base directory verification)
- **PIN / Password Protection**
  - HTTP Basic Auth (`401 Unauthorized` + `WWW-Authenticate`) protecting `/files`, `/stats`, `/now-playing`, and `/paste` (configurable in `AuthGuard.java`, default PIN: `1234`)
- **In-Memory URL Shortener & Pastebin**
  - Save URLs (`302 Found` redirect) or text snippets (`200 OK`) via `POST /paste` and share short `/p/<code>` links
- **Live PC System Monitor & Web UI**
  - Real-time uptime, active clients, total requests, JVM memory, disk space, and CPU load (`GET /stats`)
  - Multi-tab dark web dashboard served from `public/` (`index.html`, `style.css`, `app.js`)
  - Auto-prints local Wi-Fi LAN URLs on startup for instant phone/laptop access

---

## Project Structure

```text
src/main/java/
├── Main.java               # TCP server, Virtual Thread loop, HTTP parser & router
├── MediaStreamer.java      # MIME type detection & HTTP 206 byte-range streaming
├── NowPlayingTracker.java  # Tracks active audio/video streams across clients
├── AuthGuard.java          # HTTP Basic Auth PIN guard for protected routes
├── PasteStore.java         # Thread-safe in-memory URL shortener & pastebin
└── SystemMonitor.java      # Live JVM & host PC metrics (CPU, RAM, disk, uptime)

public/
├── index.html              # Multi-tab LocalCloud web interface
├── style.css               # Responsive dark-mode UI styling
└── app.js                  # Media player, live Now Playing, uploads, pastebin & stats
```

---

## Quick Start

### Prerequisites
- **Java 25** (or Java 21+ with Virtual Threads)

### Compile & Run
```bash
javac -d target/classes src/main/java/*.java
java -cp target/classes Main
```

By default, uploaded files are stored in `uploads/` (created automatically). To use a custom folder:
```bash
java -cp target/classes Main --directory /path/to/folder
```

On startup, the server prints both `http://localhost:4221` and your Wi-Fi LAN URL (e.g. `http://192.168.1.x:4221`) so you can open it from any phone or laptop on the same network.

> **Default PIN:** `1234` (enter any username when prompted by the browser). You can change or disable it in `src/main/java/AuthGuard.java`.

---

## API Endpoints

| Method | Path | Auth | Description |
| :--- | :--- | :---: | :--- |
| `GET` | `/` | No | Serves the LocalCloud web dashboard (`public/index.html`) |
| `GET` | `/echo/<text>` | No | Echoes `<text>` (supports `gzip` / `deflate`) |
| `GET` | `/user-agent` | No | Returns the caller's `User-Agent` header |
| `GET` | `/files` | Yes | Lists uploaded files as JSON |
| `GET` | `/files/<name>` | Yes | Downloads or streams a file (`200 OK` / `206 Partial Content`) |
| `POST` | `/files/<name>` | Yes | Uploads raw file bytes (`201 Created`) |
| `GET` | `/now-playing` | Yes | Returns active audio/video streams as JSON |
| `POST` | `/paste` | Yes | Saves a URL or text snippet and returns `/p/<code>` |
| `GET` | `/p/<code>` | No | Redirects (`302`) if URL, or returns text (`200 OK`) |
| `GET` | `/stats` | Yes | Returns live PC & server metrics as JSON |
