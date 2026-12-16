// Publish the operator details and bump both API policy versions in the same release.
export const policy: {
  version: string;
  operator: null | { name: string; email: string; hosting: string; backup: string };
} = { version: '2026-12-15.1', operator: null };

export function currentPolicies(service: { termsVersion?: string; privacyVersion?: string } | undefined) {
  return service?.termsVersion === policy.version && service?.privacyVersion === policy.version;
}
