import { useEffect, useRef } from 'react';
export function PageHeading({ children }: { children: string }) {
  const ref = useRef<HTMLHeadingElement>(null);
  useEffect(() => { document.title = children + ' · Finance Tracker'; ref.current?.focus(); }, [children]);
  return <h1 tabIndex={-1} ref={ref}>{children}</h1>;
}
