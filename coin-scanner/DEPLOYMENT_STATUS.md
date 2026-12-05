# NORA GOLD COIN SCANNER 2.0

The Android build uses the Railway API endpoint `https://nora-coin-scanner-api-production.up.railway.app` unless the `COIN_API_BASE_URL` GitHub Actions secret overrides it.

The API requires the `GEMINI_API_KEY` environment variable on the Railway service before image analysis can run. Never embed the key in the APK or commit it to Git.

Health endpoint: `/health`
Analysis endpoint: `POST /classify`
