# Finance Tracker frontend

Independent React 19 / TypeScript 5 / Vite 8 application. Use Node 26.14.0 and npm 11.21.3.

Run these commands from `finance-tracker-react/`.

```sh
npm ci
npm run verify
npx playwright install chromium
npm run test:e2e
```

For development, use `public/runtime-config.json` and run `npm run dev`. Public API configuration is loaded at runtime; no credential or token belongs in it.

`npm run build` produces `dist/`. Configure the artifact with `npm run configure:runtime -- --api-url https://api.example.com/api/v1 --environment staging --out dist` before independent delivery. See the [deployment runbook](deployment-operations.md). The backend does not need to be built to compile this frontend.

The application uses cookie sessions and RTK Query. M20 retires the old JWT/Axios/thunk client and its unused libraries. Browser fixture tests and the real container deployment test provide distinct evidence; neither alone establishes public launch readiness.

See the [development guide](development.md), [current module status](module-status.md) and [latest local checks](m21-scale.md#search-correction-candidate). Contract regeneration is documented in [contracts](api-contracts.md).
