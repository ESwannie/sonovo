# Sonovo Jam server

Rooms where everyone hears the same song at the same time. The app talks to it over a WebSocket at `/ws`; the protocol is in `app/src/main/java/com/lastwave/app/data/jam/JamProtocol.kt`.

State is kept in memory, so a restart ends every room and phones simply rejoin.

```
npm install
npm test
npm start        # listens on $PORT, default 8787
```

Endpoints: `/ws` (WebSocket), `/health` (for the host's health check), `/?code=ABC123` (invite page shown when someone opens a shared link).

## Deploy on Railway

1. New project, deploy from this GitHub repo.
2. In the service settings set **Root Directory** to `jam-server`. `railway.json` there supplies the start command and health check.
3. Under Networking, add the custom domain `jam.sonovo.co.za`. Railway shows a CNAME target; add that record in the DNS for `sonovo.co.za`.
4. Open `https://jam.sonovo.co.za/health`. It should say `ok`.

Railway sets `PORT` itself. There are no secrets or environment variables to configure.
