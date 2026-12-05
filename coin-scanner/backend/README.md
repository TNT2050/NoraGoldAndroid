# NORA GOLD COIN SCANNER API

FastAPI service used by the Android app to submit the front/back coin photos to Claude Sonnet 5.5.

## Required environment variable

Set `ANTHROPIC_API_KEY` in the hosting provider's secret/environment-variable settings. Never put this key in the Android app, source code, or GitHub.

## Run locally

```bash
python -m venv .venv
source .venv/bin/activate
pip install -r requirements.txt
export ANTHROPIC_API_KEY="your-key"
uvicorn server:app --host 0.0.0.0 --port 8000
```

Health check: `/health`

Classification endpoint: `POST /classify` (multipart fields: `front`, optional `back`, `coin_type`, `expected_weight`, `measured_weight`).

The result is a visual screening estimate only. It is not an authenticity certificate.
