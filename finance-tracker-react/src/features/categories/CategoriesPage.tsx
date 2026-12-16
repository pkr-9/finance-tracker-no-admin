import { useState } from 'react';
import { PageHeading } from '../../shared/ui/PageHeading';
import { TextField } from '../../shared/ui/TextField';
import { Button } from '../../shared/ui/Button';
import { ErrorNotice } from '../../shared/ui/ErrorNotice';
import type { ApiError } from '../../api/errors';
import { FinanceArea } from '../accounts/FinanceArea';
import { FinanceForm } from '../accounts/FinanceForm';
import { useCategoriesQuery } from '../accounts/ledgerApi';
import type { Scope, Category } from '../accounts/ledgerApi';
import type { Workspace } from '../workspaces/workspaceApi';

export function Component() { return <FinanceArea>{(scope, area) => <Categories scope={scope} area={area} />}</FinanceArea>; }
function Categories({ scope, area }: { scope: Scope; area: Workspace }) {
  const [includeArchived, setIncludeArchived] = useState(false); const categories = useCategoriesQuery({ ...scope, includeArchived });
  const owner = area.role === 'OWNER' && area.status === 'ACTIVE';
  return <><PageHeading>Categories</PageHeading><p>Organize income and spending in {area.name}. Renaming keeps past entries connected; archiving removes a category from new choices.</p>
    <label className="checkbox"><input type="checkbox" checked={includeArchived} onChange={e => setIncludeArchived(e.target.checked)} /> Show archived categories</label>
    {categories.error && <ErrorNotice error={categories.error as ApiError} retry={() => { void categories.refetch(); }} />}
    {!categories.currentData && !categories.error && <p role="status">Loading categories…</p>}
    {categories.currentData?.map(category => <CategoryRow key={`${category.id}:${category.version}`} scope={scope} category={category} owner={owner} />)}
    {owner && <section className="account-section"><h2>Add a category</h2><p>Up to 200 categories per area, including defaults and archived categories. The two Uncategorized defaults always remain available.</p>
      <FinanceForm scope={scope} path={`/workspaces/${scope.workspaceId}/categories`} label="Create category" body={data => ({ name: data.get('name'), applicableTo: data.get('applicableTo') })}>
        <TextField label="New category name" name="name" required maxLength={100} /><label>Category type<select name="applicableTo" defaultValue="EXPENSE"><option value="EXPENSE">Expense</option><option value="INCOME">Income</option></select></label>
      </FinanceForm></section>}
    <Button onClick={() => { void categories.refetch(); }}>Reload saved categories</Button><p>Reloading replaces changed forms. Copy any unsaved changes you want to keep first.</p></>;
}
function CategoryRow({ scope, category, owner }: { scope: Scope; category: Category; owner: boolean }) {
  const [editing, setEditing] = useState(false);
  return <article className="member-row"><h2>{category.name}</h2><p>{category.applicableTo === 'INCOME' ? 'Income' : 'Expense'}{category.archived ? ' · Archived' : ''}{category.defaultCategory ? ' · Default' : ''}</p>
    {owner && !category.defaultCategory && <Button onClick={() => setEditing(!editing)}>Edit {category.name}</Button>}
    {owner && editing && <FinanceForm scope={scope} path={`/workspaces/${scope.workspaceId}/categories/${category.id}`} patch version={category.version} label="Save category" body={data => ({ name: data.get('name'), archived: data.get('archived') === 'on' })} onSuccess={() => setEditing(false)}>
      <TextField label="Category name" name="name" defaultValue={category.name} required maxLength={100} /><label className="checkbox"><input name="archived" type="checkbox" defaultChecked={category.archived} /> Archive this category</label><p>Existing entries keep this category. Its income or expense type cannot change.</p>
    </FinanceForm>}</article>;
}
