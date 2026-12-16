import type { ReactNode } from 'react';
import { useSelector } from 'react-redux';
import { Navigate, Link } from 'react-router-dom';
import type { RootState } from '../../app/store';
export function ProtectedPage({ children, verified = false }: { children: ReactNode; verified?: boolean }) {
  const { status, session } = useSelector((state: RootState) => state.identity);
  if (status === 'checking') return <p role="status" className="page">Checking your account…</p>;
  if (!session) return <Navigate to="/sign-in" replace />;
  if (verified && !session.user.emailVerified) return <div className="page"><h1>Verify your email first</h1><p>Open the link in your email to use financial features.</p><Link to="/resend-verification">Send a new link</Link></div>;
  return children;
}
