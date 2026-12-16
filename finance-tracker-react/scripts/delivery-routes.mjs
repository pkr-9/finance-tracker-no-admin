// Static hosts rewrite only client routes. Missing config/assets must remain 404s.
export const deliveryRoutes = [
  '/', '/overview', '/notifications', '/support', '/service', '/help', '/account',
  '/areas', '/onboarding', '/join-household', '/terms', '/privacy', '/deletion-receipt',
  '/sign-in', '/register', '/recover-password', '/resend-verification',
  '/reset-password', '/verify-email', '/confirm-email', '/settings/*', '/w/*', '/exports/*',
];
