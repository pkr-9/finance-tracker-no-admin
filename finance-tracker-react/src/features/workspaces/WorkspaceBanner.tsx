import { skipToken } from '@reduxjs/toolkit/query';
import { useSelector } from 'react-redux';
import { Link } from 'react-router-dom';
import type { RootState } from '../../app/store';
import { useWorkspaceQuery } from './workspaceApi';
export function WorkspaceBanner() {
  const actor = useSelector((state: RootState) => state.identity.session?.user.id);
  const id = useSelector((state: RootState) => state.workspaceScope.id);
  const { currentData: area } = useWorkspaceQuery(actor && id ? { actorId: actor, workspaceId: id } : skipToken);
  if (!id || !actor) return null;
  return <aside className="scope-banner" aria-label="Current finance area">{area ? <><strong>{area.name}</strong><span>{area.kind === 'HOUSEHOLD' ? 'Shared household' : area.kind === 'FREELANCE' ? 'Private freelance area' : 'Private personal area'}</span></> : <span>Checking area access…</span>}<Link to="/areas">Change area</Link></aside>;
}
