export function input(form: FormData, name: string): string {
  return String(form.get(name) ?? '').trim();
}
