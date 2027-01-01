import { Link } from 'react-router';
import { useSession } from '../../api/session';
import PageHeader from '../../components/PageHeader';
import QuestionList from '../../components/QuestionList';
import EarningsExample from './EarningsExample';
import styles from './BecomeHostPage.module.css';
import { HOST_FAQS } from './faqs';

export default function BecomeHostPage() {
  const signedIn = useSession().status === 'authenticated';
  return (
    <>
      <title>Become a host | EVShare</title>
      <PageHeader
        title="Share your charger, keep control of it"
        intro="You choose the price, the hours and the house rules. Drivers book the time you leave open."
      />

      <section className={`container section ${styles.split}`}>
        <div className="prose">
          <h2>What you earn</h2>
          <p>
            You set an hourly price and can add a minimum charge for short stays. Drivers pay exactly what you list.
            EVShare deducts 12% and the rest is yours.
          </p>
          <p>Price changes apply to new bookings only, so a booking you already have never changes.</p>
        </div>
        <EarningsExample />
      </section>

      <section className={styles.tinted}>
        <div className={`container section ${styles.split}`}>
          <div className="prose">
            <h2>What you need to start</h2>
            <p>
              Any home, shop, office or housing society charger can be listed, as long as you are allowed to share it and
              a visitor can park there safely.
            </p>
          </div>
          <ul className={styles.needs}>
            <li>An EVShare account with a confirmed email and a mobile number</li>
            <li>One identity document, such as Aadhaar, PAN or a driving licence</li>
            <li>A bank account for payouts</li>
            <li>At least one photo of the charger and its parking spot</li>
            <li>For businesses: a registration document, such as a GST certificate</li>
          </ul>
        </div>
      </section>

      <section className={`container section ${styles.split}`}>
        <div className="prose">
          <h2>Questions hosts ask</h2>
          <p>
            <Link to={signedIn ? '/host/onboarding' : '/register'} className="button">
              {signedIn ? 'Start hosting' : 'Sign up to host'}
            </Link>
          </p>
        </div>
        <QuestionList items={HOST_FAQS} />
      </section>
    </>
  );
}
