import { Link } from 'react-router';
import PageHeader from '../../components/PageHeader';
import QuestionList from '../../components/QuestionList';
import { DRIVER_FAQS, HOST_FAQS } from './faqs';
import styles from './FaqPage.module.css';

export default function FaqPage() {
  return (
    <>
      <title>FAQ | EVShare</title>
      <PageHeader title="Questions and answers" intro="Booking, pricing, cancellations and hosting." />
      <div className={`container section ${styles.groups}`}>
        <section>
          <h2>For drivers</h2>
          <QuestionList items={DRIVER_FAQS} />
        </section>
        <section>
          <h2>For hosts</h2>
          <QuestionList items={HOST_FAQS} />
        </section>
        <p>
          Didn’t find your answer? <Link to="/contact">Contact us</Link>
        </p>
      </div>
    </>
  );
}
