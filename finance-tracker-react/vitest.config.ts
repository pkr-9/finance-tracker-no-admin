import { defineConfig } from 'vitest/config';
import react from '@vitejs/plugin-react';

export default defineConfig({
  plugins: [react()],
  test: {
    maxWorkers: 2,
    environment: 'jsdom',
    environmentOptions: { jsdom: { url: 'http://localhost:8080/' } },
    setupFiles: ['./src/test/setup.ts'],
    include: ['src/**/*.test.{ts,tsx}'],
    clearMocks: true,
    restoreMocks: true,
    coverage: {
      provider: 'v8',
      reporter: ['text', 'lcov', 'json-summary'],
      include: ['src/api/{baseQuery,commands,csrf,errors,tags}.ts', 'src/app/{config,store}.ts', 'src/shared/{money,dates}.ts', 'src/features/reports/{filters,chartGeometry}.ts', 'src/features/budgets/budgetValues.ts', 'src/features/recurring/recurringValues.ts', 'src/features/household/householdValues.ts'],
      thresholds: { lines: 80, statements: 80, functions: 80, branches: 70 },
    },
  },
});
