import { Link, useNavigate } from 'react-router';
import type { FormEvent } from 'react';
import Field from '../../components/Field';
import { formatMoney } from '../../lib/formatMoney';
import DayStrip, { DayScale } from '../search/DayStrip';
import { CONNECTOR_NAMES, SAMPLE_CHARGERS } from '../search/sampleChargers';
import EarningsExample from './EarningsExample';
import styles from './HomePage.module.css';

export default function HomePage() {
  const navigate = useNavigate();

  function handleSearch(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const place = String(new FormData(event.currentTarget).get('place')).trim();
    void navigate(place ? `/chargers?${new URLSearchParams({ place })}` : '/chargers');
  }

  return (
    <>
      <title>EVShare | Book an EV charger near you</title>

      <section className={`on-dark ${styles.hero}`}>
        <div className={`container ${styles.heroGrid}`}>
          <div>
            <h1>Book a neighbour’s EV charger by the hour</h1>
            <p className={styles.lead}>
              Homes, shops and offices near you have chargers that sit idle for most of the day. Reserve the hours you
              need and plug in when you arrive.
            </p>
            <form role="search" className={styles.search} onSubmit={handleSearch}>
              <Field label="Where do you want to charge?">
                {(control) => <input {...control} name="place" maxLength={100} placeholder="City or area" />}
              </Field>
              <button type="submit" className="button button-electric">
                Find chargers
              </button>
            </form>
            <p className={styles.hostLink}>
              Have a charger? <Link to="/become-a-host">Share it and earn</Link>
            </p>
          </div>

          <figure className={styles.board}>
            <figcaption>Example day: green hours are free to book</figcaption>
            <ul>
              {SAMPLE_CHARGERS.slice(0, 4).map((charger) => (
                <li key={charger.name}>
                  <p>
                    <strong>
                      {charger.area}, {charger.city}
                    </strong>
                    <span>{formatMoney(charger.hourlyRate)}/hour</span>
                  </p>
                  <p className={styles.spec}>
                    {CONNECTOR_NAMES[charger.connectorType]}, {charger.powerKw} kW
                  </p>
                  <DayStrip free={charger.free} />
                </li>
              ))}
            </ul>
            <DayScale />
          </figure>
        </div>
      </section>

      <section className="section container">
        <h2>From low battery to plugged in</h2>
        <ol className={styles.steps}>
          <li>
            <h3>Find a match</h3>
            <p>Filter by area, connector and power, and compare hourly prices before you commit.</p>
          </li>
          <li>
            <h3>Reserve your hours</h3>
            <p>Pick a start time and a length from 30 minutes. The slot is held for you while you pay.</p>
          </li>
          <li>
            <h3>Drive over and charge</h3>
            <p>Once your booking is confirmed you get the exact address and the host’s access instructions.</p>
          </li>
        </ol>
        <Link to="/how-it-works">See how booking works, including cancellations</Link>
      </section>

      <section className={styles.privacy}>
        <div className={`section container ${styles.privacyGrid}`}>
          <div className="prose">
            <h2>A home address stays private until it is needed</h2>
            <p>
              Many chargers are on someone’s driveway. Listings show the neighbourhood only, and the full address goes to
              one person: the driver with a confirmed booking.
            </p>
          </div>
          <dl className={styles.compare}>
            <div>
              <dt>Everyone sees</dt>
              <dd>Neighbourhood and city</dd>
              <dd>An approximate spot, within 500 m</dd>
              <dd>Price, connector, power and free hours</dd>
            </div>
            <div>
              <dt>After a confirmed booking</dt>
              <dd>The exact address</dd>
              <dd>Parking and access instructions</dd>
              <dd>The host’s phone number</dd>
            </div>
          </dl>
        </div>
      </section>

      <section className="section container">
        <div className={styles.hosts}>
          <div className="prose">
            <h2>Your charger can earn while your car is out</h2>
            <p>
              Set your own hourly price and the hours you want to share. Listing is free. EVShare takes 12% of each
              booking and the rest is yours.
            </p>
            <p>
              <Link to="/become-a-host" className="button">
                Become a host
              </Link>
            </p>
          </div>
          <EarningsExample />
        </div>
      </section>
    </>
  );
}
