import { policy } from '../identity/policy';
import { Link } from 'react-router-dom';
import { PageHeading } from '../../shared/ui/PageHeading';
export function HomePage() {
  return <><section className="hero"><div className="hero-copy"><p className="eyebrow">Your money, with a clearer picture</p><PageHeading>A little clarity goes a long way.</PageHeading>
    <p className="lead">Track everyday spending, split household bills and see which freelance invoices are still unpaid.</p>
    <Link className="button primary" to="/service">Check service status <span aria-hidden="true">↗</span></Link>
    {!policy.operator && <p className="fine-print">This is a test environment. Use made-up details and sample files only.</p>}</div>
    <aside className="release-card" aria-label="Available features">
      <span className="badge">INR</span><h2>Start with a transaction.</h2>
      <p>Enter transactions by hand or import a CSV file. You can review each row before saving.</p>
      <ul><li>Set monthly budgets</li><li>Share expenses and settle balances</li><li>Track invoices, payments and withholding</li></ul>
      <p className="fine-print">All amounts are in INR. Bank sync is unavailable.</p>
    </aside></section>
    <section aria-labelledby="people-heading"><div className="section-heading"><p className="eyebrow">Who it’s for</p><h2 id="people-heading">Different lives. Everyday money.</h2></div><div className="cards">
      <article><span className="card-number" aria-hidden="true">01</span><h3>For yourself</h3><p>Plan monthly spending, follow account balances and make room for the things that matter.</p></article>
      <article><span className="card-number" aria-hidden="true">02</span><h3>For your household</h3><p>Keep shared costs clear, settle fairly and choose what stays private.</p></article>
      <article><span className="card-number" aria-hidden="true">03</span><h3>For your freelance work</h3><p>Connect invoices, payments and business expenses without losing sight of personal finances.</p></article>
    </div></section></>;
}
