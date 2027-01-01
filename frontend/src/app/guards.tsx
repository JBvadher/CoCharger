import { Link, Navigate, Outlet, useLocation, useOutletContext } from 'react-router';
import { restoreSession, useSession, type Role, type SessionUser } from '../api/session';
import LoadError from '../components/LoadError';

// Guards decide what to show. The backend checks every request again (docs/architecture.md §6).

/** Signed-in users only; hands the user to the pages below as outlet context. */
export function RequireAuth() {
  const session = useSession();
  const { pathname, search } = useLocation();

  if (session.status === 'authenticated') return <Outlet context={session.user} />;
  if (session.status === 'anonymous') {
    // After logging out on purpose, the next login should not reopen the page that was left.
    const state = session.ended === 'logout' ? null : { from: pathname + search };
    return <Navigate to="/login" replace state={state} />;
  }
  return (
    <main id="main" tabIndex={-1} className="container section">
      {session.status === 'loading' ? (
        <p role="status">Loading your account…</p>
      ) : (
        <LoadError
          message="We can’t reach EVShare to open your account. Check your connection and try again."
          onRetry={() => void restoreSession()}
        />
      )}
    </main>
  );
}

/** Used inside RequireAuth. */
export function RequireRole({ role }: { role: Role }) {
  const user = useOutletContext<SessionUser>();
  if (user.roles.includes(role)) return <Outlet context={user} />;
  return (
    <>
      <title>No access | EVShare</title>
      <h1>You don’t have access to this page</h1>
      <p>It is only open to {role === 'ADMIN' ? 'EVShare administrators' : `${role.toLowerCase()}s`}.</p>
      <p>
        <Link to="/account/profile">Go to your profile</Link>
      </p>
    </>
  );
}
