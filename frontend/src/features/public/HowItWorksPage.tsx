import { Link } from 'react-router';
import PageHeader from '../../components/PageHeader';
import StepList from './StepList';
import styles from './HowItWorksPage.module.css';

const DRIVER_STEPS = [
  {
    title: 'Add your EV',
    text: 'Create an account, confirm your email and add your car with its connector types, so you only book chargers that fit.',
  },
  {
    title: 'Choose a charger',
    text: 'Search by area and compare price, power, connector and free hours. Locations are approximate until you book.',
  },
  {
    title: 'Pick your time',
    text: 'Book from 30 minutes up to 12 hours, in half-hour steps. Some hosts set a shorter maximum or ask for more notice.',
  },
  {
    title: 'Pay to confirm',
    text: 'You see the full price first. Your slot is held for 10 minutes while you pay, and nobody else can take it in that time.',
  },
  {
    title: 'Arrive and plug in',
    text: 'The exact address and access instructions appear once the booking is confirmed. Please leave on time for the next driver.',
  },
];

const HOST_STEPS = [
  { title: 'Get verified', text: 'Switch on hosting in your account, then share an identity document and your payout details.' },
  { title: 'Describe your charger', text: 'Add photos, connector, power, parking and house rules, and set your hourly price.' },
  { title: 'Open your hours', text: 'Choose weekly hours. Block a date, a holiday or a few hours whenever you need the charger.' },
  { title: 'Go live', text: 'We review every listing before drivers can see it. After approval you publish it, and you can pause it any time.' },
];

export default function HowItWorksPage() {
  return (
    <>
      <title>How it works | EVShare</title>
      <PageHeader
        title="How EVShare works"
        intro="Drivers book time at a charger. Hosts decide when it is free and what an hour costs."
      />
      <div className={`container section ${styles.columns}`}>
        <section>
          <h2>Booking a charger</h2>
          <StepList steps={DRIVER_STEPS} />
          <Link to="/chargers" className="button">
            Find chargers
          </Link>
        </section>
        <section>
          <h2>Sharing a charger</h2>
          <StepList steps={HOST_STEPS} />
          <Link to="/become-a-host" className="button button-outline">
            Become a host
          </Link>
        </section>
      </div>

      <section className={styles.refunds}>
        <div className="container section">
          <h2>If plans change</h2>
          <table>
            <caption>What you get back when you cancel a confirmed booking</caption>
            <thead>
              <tr>
                <th scope="col">When you cancel</th>
                <th scope="col">Refund</th>
              </tr>
            </thead>
            <tbody>
              <tr>
                <td>24 hours or more before the start</td>
                <td>100%</td>
              </tr>
              <tr>
                <td>Between 2 and 24 hours before</td>
                <td>50%</td>
              </tr>
              <tr>
                <td>Less than 2 hours before</td>
                <td>No refund</td>
              </tr>
              <tr>
                <td>The host cancels, at any time</td>
                <td>100%</td>
              </tr>
            </tbody>
          </table>
        </div>
      </section>
    </>
  );
}
