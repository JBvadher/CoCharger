import { Link } from 'react-router';
import PageHeader from '../components/PageHeader';

export default function NotFoundPage() {
  return (
    <>
      <title>Page not found | EVShare</title>
      <PageHeader title="Page not found" intro="The address may be mistyped, or the page may have moved." />
      <div className="container section">
        <Link to="/" className="button">
          Go to the home page
        </Link>
      </div>
    </>
  );
}
