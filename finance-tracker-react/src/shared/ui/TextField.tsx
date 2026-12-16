import { useId } from 'react';
import type { InputHTMLAttributes } from 'react';
export function TextField({ label, error, hint, id, ...props }: InputHTMLAttributes<HTMLInputElement> & { label: string; error?: string; hint?: string }) {
  const generated = useId();
  const inputId = id ?? generated;
  const descriptions = [hint && inputId + '-hint', error && inputId + '-error', props['aria-describedby']].filter(Boolean).join(' ') || undefined;
  return <div className="field"><label htmlFor={inputId}>{label}</label>
    {hint && <p id={inputId + '-hint'}>{hint}</p>}
    <input {...props} id={inputId} aria-invalid={error ? true : props['aria-invalid']} aria-describedby={descriptions} />
    {error && <p className="field-error" id={inputId + '-error'}>{error}</p>}
  </div>;
}
