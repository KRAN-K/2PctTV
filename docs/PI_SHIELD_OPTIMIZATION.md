# Raspberry Pi and NVIDIA Shield optimization

## Target roles

- **Raspberry Pi 5 (8GB + SSD):** run the optional sports API and other server-side catalog/provider services in ARM64 containers. The Pi is the household backend; it does not run this Android APK under Raspberry Pi OS/Debian.
- **NVIDIA Shield TV Pro:** run Euthopiar as the Android TV playback and browsing client. Hardware video decoding remains delegated to Android MediaCodec/Media3; do not force software decoding for normal playback.
- **Android installed directly on Raspberry Pi hardware:** the app detects Pi board identifiers and applies the device profile. This is separate from running the app on Debian.

## Pi sports API container

The sports API image uses the official multi-architecture Node 22 Alpine base image, so Docker can build/run it on ARM64. It uses a 384 MB Node heap ceiling, bounded request/cache maps, request coalescing, short upstream timeouts, and a bounded connection count. The Compose profile applies a 512 MB memory limit, one CPU, read-only root filesystem, dropped Linux capabilities, and a health check.

From the `sports-backend` directory on the Pi:

```bash
export API_FOOTBALL_KEY='your-provider-key'
export PI_SPORTS_BIND_ADDRESS='100.65.45.39' # Pi Tailscale IP; alternatively its reserved LAN IP
docker compose -f docker-compose.pi.yml up -d --build
curl http://127.0.0.1:8082/health
```

The container listens on host port 8082. Use the Pi's Tailscale/LAN address from the Shield, for example `http://100.65.45.39:8082`. Restrict inbound access to the household LAN/Tailscale network with the Pi firewall; do not expose this unauthenticated API directly to the public internet. The default Compose binding is loopback-only until `PI_SPORTS_BIND_ADDRESS` is set.

The API key remains on the Pi and is never packaged into the Android APK. A single Pi cache plus in-flight request coalescing means several household screens requesting the same fixture share one upstream request. Respect the upstream sports API quota; do not enable rapid polling.

## Shield Pro tuning in the Android client

The app detects Android TV/Leanback and NVIDIA Shield devices and adjusts poster loading and request concurrency for a 10-foot interface. The Shield profile uses a 20% Coil memory-cache ceiling, bounded image/network parallelism and shorter image crossfades. The player recognizes Shield hardware as a capable decoder device even though its system RAM is around 3 GB, allowing the larger 128 MB media buffer when the OS does not mark the device low-RAM.

The manifest declares touchscreen optional and advertises a Leanback launcher entry while preserving the regular phone launcher. Existing Media3 hardware decoder selection and D-pad focus behavior remain intact.

## Validation

- Run `npm run check` and `docker build -t euthopiar-sports-api:pi .` in this directory.
- On the Pi, check `docker stats euthopiar-sports-api` and `docker inspect --format '{{.State.Health.Status}}' euthopiar-sports-api`.
- On the Shield, verify the app appears in the Android TV launcher, remote D-pad focus is visible, and 4K/HDR/audio passthrough are tested against the actual display and receiver. Codec support varies by stream/container and firmware; no universal 4K/HDR guarantee is implied.
