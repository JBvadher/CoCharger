import { Link } from 'react-router';
import PageHeader from '../../components/PageHeader';

export default function AboutPage() {
  return (
    <>
      <title>About | EVShare</title>
      <PageHeader
        title="More places to charge, already built"
        intro="EVShare connects EV drivers in India with the chargers their neighbours and local businesses already own."
      />
      <div className="container section">
        <div className="prose">
          <h2>Why we are building this</h2>
          <p>
            Owning an EV is easy when you have a parking spot and a wall box. Plenty of people have neither: they live in
            apartments, park on the street, or are a long way from home when the battery runs low.
          </p>
          <p>
            Meanwhile, a home charger is busy for a few hours a night and idle for the rest of the day. Sharing those
            hours gives drivers somewhere dependable to charge, and helps owners recover what they spent on the charger.
          </p>
          <h2>What we hold ourselves to</h2>
          <p>
            <strong>A booked slot is yours.</strong> Two drivers can never hold the same hours at the same charger.
          </p>
          <p>
            <strong>Clear prices.</strong> You see the full amount before you pay, and hosts see the commission before
            they list.
          </p>
          <p>
            <strong>Care with home addresses.</strong> Exact locations are shared only with a driver who has a confirmed
            booking.
          </p>
          <p>
            <strong>Checked hosts and listings.</strong> Hosts verify their identity, and a person reviews each charger
            before it goes live.
          </p>
          <p>
            <Link to="/how-it-works">See how EVShare works</Link>
          </p>
        </div>
      </div>
    </>
  );
}
