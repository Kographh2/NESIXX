# NESIX Unified Music API (Node.js + `ytmusic-api`)

Backend metadata, rekomendasi beranda global, pencarian lagu/artis, album, dan lirik untuk **NESIX** — menggunakan paket npm [`ytmusic-api`](https://npmx.dev/package/ytmusic-api) (`^6.0.0`) **tanpa Redis** (pure in-memory TTL cache + `SingleFlight`).

- Domain produksi: `https://nesix.biz.id`
- Runtime: Node.js `>=18` (ESM, tanpa Express/Fastify)
- Region default: Global (`ZZ` / `en`, tanpa region lock)
- Cache: In-memory TTL cache (`1800s` untuk Home & Charts, `300s` untuk Search, `3600s` untuk Lirik)

## Endpoints

| Method | Path | Keterangan |
|---|---|---|
| `GET` | `/api/v1/health` | Status API, provider `ytmusic-api`, statistik cache memori |
| `GET` | `/api/v1/search?q=...&limit=12` | Cari lagu menggunakan `searchSongs(q, { limit })` |
| `GET` | `/api/v1/home?refresh=false` | Feed beranda global dari `getHomeSections()` |
| `GET` | `/api/v1/charts?country=...` | Kumpulan lagu unggulan dari `getHomeSections()` |
| `GET` | `/api/v1/lyrics/{video_id}` | Lirik dari `getTimedLyrics()` dengan fallback `getLyrics()` tanpa timestamp palsu |
| `GET` | `/api/v1/album/{browse_id}` | Metadata album dan daftar lagu dari `getAlbum()` |

## Menjalankan Lokal

```bash
cd backend
cp .env.example .env
npm install
npm start
```

## Menjalankan Tes

```bash
node --test backend/tests/backend.test.js
```

## Deploy ke `https://nesix.biz.id` (Vercel)

1. Import folder `backend/` ke project baru di Vercel.
2. Tambahkan custom domain **`nesix.biz.id`** (dan `www.nesix.biz.id` jika perlu) di dashboard Vercel.
3. Atur Environment Variables dari `backend/.env.example` (opsional `YTMUSIC_COOKIES`; tidak perlu `REDIS_URL`).

## Catatan Pemutaran Audio

`ytmusic-api` hanya dipakai untuk **metadata, rekomendasi beranda, album, up-next, dan lirik** — tidak menggunakan `yt-dlp`, tidak mendekode URL stream terproteksi, dan tidak mengekspos `formats`/`adaptiveFormats`.
- Lagu YouTube Music diputar **penuh langsung di dalam aplikasi NESIX** menggunakan official YouTube IFrame Embed Player yang terlihat di layar lirik/pemutar.
- File audio lokal perangkat diputar **penuh** langsung di Media3 ExoPlayer dengan equalizer, crossfade, dan lirik layar kunci.
- Tidak ada preview 30 detik maupun label `META` di aplikasi.
