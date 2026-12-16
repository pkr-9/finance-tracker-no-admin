import type { ButtonHTMLAttributes } from 'react';
export function Button({ pending = false, disabled, children, ...props }: ButtonHTMLAttributes<HTMLButtonElement> & { pending?: boolean }) {
  return <button type="button" {...props} disabled={disabled || pending} aria-busy={pending}>{pending ? 'Please wait…' : children}</button>;
}
