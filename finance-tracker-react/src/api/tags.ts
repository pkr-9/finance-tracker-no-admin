type Resource = 'Household' | 'Accounts' | 'Transactions' | 'Budgets' | 'Reports' | 'Categories' | 'Members' | 'Invitations' | 'Invoices' | 'Imports' | 'Rules' | 'Profile' | 'Sessions' | 'Workspaces';
export function workspaceTag(actorId: string, workspaceId: string, resource: Resource, id = 'LIST') {
  return { type: 'Scoped' as const, id: JSON.stringify(['workspace', actorId, workspaceId, resource, id]) };
}
export function actorTag(actorId: string, resource: Resource, id = 'LIST') {
  return { type: 'Scoped' as const, id: JSON.stringify(['actor', actorId, resource, id]) };
}
