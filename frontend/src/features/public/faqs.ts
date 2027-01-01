import type { Question } from '../../components/QuestionList';

export const DRIVER_FAQS: Question[] = [
  {
    question: 'Do I pay for time or for electricity?',
    answer:
      'For time. Hosts set an hourly price and you pay for the hours you book, so you know the full cost before you confirm. Electricity used is not metered or billed separately.',
  },
  {
    question: 'How do I know a charger fits my car?',
    answer:
      'Every listing shows its connector, such as Type 2 or CCS2, and its power in kW. Add your car to your account and EVShare checks that it matches before you can book.',
  },
  {
    question: 'How long can I book for?',
    answer:
      'From 30 minutes to 12 hours, in half-hour steps, up to 30 days ahead. Bookings need at least 30 minutes’ notice. A host can set tighter limits for their charger.',
  },
  {
    question: 'Why can’t I see the exact address?',
    answer:
      'Many chargers are at people’s homes. Listings show the area and an approximate position within 500 metres. You get the exact address and access instructions once your booking is confirmed.',
  },
  {
    question: 'What happens if I cancel?',
    answer:
      'You get a full refund 24 hours or more before the start, and half between 2 and 24 hours before. Later than that there is no refund. If the host cancels, you always get everything back.',
  },
];

export const HOST_FAQS: Question[] = [
  {
    question: 'What does it cost to list my charger?',
    answer:
      'Listing is free. EVShare keeps a 12% commission from each booking, taken out of the amount the driver pays. Drivers pay your listed price with nothing added.',
  },
  {
    question: 'Do I need a smart charger?',
    answer:
      'No. Bookings are based on time, so an ordinary wall box or a 15 A domestic socket works. You don’t need to connect any hardware to EVShare.',
  },
  {
    question: 'Can I still use my own charger?',
    answer:
      'Yes. You choose the weekly hours you share, and you can block dates, holidays or a few hours, or close the charger for a while. Hours that already have a booking stay with that driver unless you cancel it.',
  },
  {
    question: 'When do I get paid?',
    answer: 'Earnings from a booking become available for payout 7 days after it is completed.',
  },
  {
    question: 'Do I need a separate account to host?',
    answer: 'No. One account covers both. You can book other people’s chargers and share your own.',
  },
];
