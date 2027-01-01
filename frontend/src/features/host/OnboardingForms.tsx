import { useState } from 'react';
import { errorMessage } from '../../api/errorMessage';
import { useApiData } from '../../api/useApiData';
import Choices from '../../components/Choices';
import Field from '../../components/Field';
import Form, { text } from '../../components/Form';
import LoadError from '../../components/LoadError';
import AddressForm from '../account/AddressForm';
import { getAddresses, type Address } from '../account/api';
import {
  acceptAgreement,
  saveBankAccount,
  saveBusinessDetails,
  saveHostProfile,
  uploadDocument,
  type HostProfileInput,
  type HostType,
  type Onboarding,
} from './api';
import styles from '../../components/Page.module.css';
import { BUSINESS_DOCUMENTS, IDENTITY_DOCUMENTS } from './labels';
import { validateBankAccount, validateBusinessDetails, validateDocument, validateHostProfile } from './validation';

interface StepProps {
  onboarding: Onboarding;
  /** Shows the saved state; the page moves to the next step. */
  onSaved: (saved: Onboarding) => void;
}

const CONTINUE = { submitLabel: 'Save and continue', pendingLabel: 'Saving…' };

interface ProfileFieldsProps {
  submitLabel: string;
  pendingLabel: string;
  initial?: Pick<Onboarding, 'hostType' | 'displayName' | 'bio'>;
  /** A verified host keeps the host type. */
  fixedType?: HostType;
  onSubmit: (input: HostProfileInput) => Promise<string | void>;
}

/** Used to start hosting and to change the host profile later. */
export function HostProfileFields({ submitLabel, pendingLabel, initial, fixedType, onSubmit }: ProfileFieldsProps) {
  return (
    <Form
      submitLabel={submitLabel}
      pendingLabel={pendingLabel}
      validate={validateHostProfile}
      onSubmit={(data) =>
        onSubmit({
          hostType: text(data, 'hostType') as HostType,
          displayName: text(data, 'displayName'),
          bio: text(data, 'bio') || null,
        })
      }
    >
      {(errors) => (
        <>
          {fixedType ? (
            <input type="hidden" name="hostType" value={fixedType} />
          ) : (
            <Choices
              type="radio"
              legend="Who is hosting?"
              name="hostType"
              options={[
                { value: 'INDIVIDUAL', label: 'Me', hint: 'A charger at home or on my own property' },
                { value: 'BUSINESS', label: 'A business', hint: 'A registered shop, office, hotel or company' },
              ]}
              selected={[initial?.hostType ?? 'INDIVIDUAL']}
              error={errors.hostType}
            />
          )}
          <Field label="Name drivers will see" error={errors.displayName}>
            {(control) => (
              <input {...control} name="displayName" maxLength={60} defaultValue={initial?.displayName ?? ''} />
            )}
          </Field>
          <Field label="About you (optional)" hint="Shown to drivers. Leave out phone numbers and addresses." error={errors.bio}>
            {(control) => <textarea {...control} name="bio" rows={4} maxLength={1000} defaultValue={initial?.bio ?? ''} />}
          </Field>
        </>
      )}
    </Form>
  );
}

export function ProfileStep({ onboarding, onSaved }: StepProps) {
  return (
    <HostProfileFields
      {...CONTINUE}
      initial={onboarding}
      onSubmit={async (input) => onSaved(await saveHostProfile(input))}
    />
  );
}

export function AddressStep({ onboarding, onSaved }: StepProps) {
  const { data: addresses, setData: setAddresses, error, reload } = useApiData(getAddresses);
  const [adding, setAdding] = useState(false);
  const [chosen, setChosen] = useState(onboarding.business.address?.id);
  const business = onboarding.hostType === 'BUSINESS';

  if (error !== null) return <LoadError message={errorMessage(error)} onRetry={reload} />;
  if (!addresses) return <p role="status">Loading your addresses…</p>;
  if (adding || addresses.length === 0) {
    return (
      <>
        {addresses.length === 0 && <p>You haven’t saved an address yet, so add one first.</p>}
        <AddressForm
          address={null}
          onSaved={(saved: Address) => {
            setAddresses([...addresses, saved]);
            setChosen(saved.id);
            setAdding(false);
          }}
          onCancel={addresses.length > 0 ? () => setAdding(false) : undefined}
        />
      </>
    );
  }
  return (
    <Form
      {...CONTINUE}
      validate={(data) => validateBusinessDetails(data, business)}
      onSubmit={async (data) =>
        onSaved(
          await saveBusinessDetails({
            addressId: Number(text(data, 'addressId')),
            legalName: text(data, 'legalName') || null,
            gstin: text(data, 'gstin').toUpperCase() || null,
          }),
        )
      }
      actions={() => (
        <button type="button" className="button button-outline" onClick={() => setAdding(true)}>
          Add another address
        </button>
      )}
    >
      {(errors) => (
        <>
          <Choices
            type="radio"
            legend={business ? 'Business address' : 'Your address'}
            hint="Only you and EVShare administrators can see it. Each charger gets its own address later."
            name="addressId"
            options={addresses.map((address) => ({
              value: String(address.id),
              label: address.label ?? address.line1,
              hint: [address.label && address.line1, address.city, address.postalCode].filter(Boolean).join(', '),
            }))}
            selected={chosen === undefined ? [] : [String(chosen)]}
            error={errors.addressId}
          />
          {business && (
            <>
              <Field label="Registered business name" error={errors.legalName}>
                {(control) => (
                  <input
                    {...control}
                    name="legalName"
                    autoComplete="organization"
                    maxLength={150}
                    defaultValue={onboarding.business.legalName ?? ''}
                  />
                )}
              </Field>
              <Field label="GSTIN (optional)" error={errors.gstin}>
                {(control) => (
                  <input {...control} name="gstin" maxLength={15} defaultValue={onboarding.business.gstin ?? ''} />
                )}
              </Field>
            </>
          )}
        </>
      )}
    </Form>
  );
}

export function DocumentStep({ onboarding, onSaved, kind }: StepProps & { kind: 'IDENTITY' | 'BUSINESS_REGISTRATION' }) {
  const documents = kind === 'IDENTITY' ? IDENTITY_DOCUMENTS : BUSINESS_DOCUMENTS;
  const uploaded = onboarding.verifications.find((v) => v.type === kind && v.status === 'PENDING');
  return (
    <>
      {uploaded?.documentType && (
        <p className="notice">
          Uploaded: {documents[uploaded.documentType]} ending in {uploaded.last4}. Uploading another file replaces it.
        </p>
      )}
      <Form
        submitLabel="Upload and continue"
        pendingLabel="Uploading…"
        validate={validateDocument}
        onSubmit={async (data) => onSaved(await uploadDocument(data))}
      >
        {(errors) => (
          <>
            <Field
              label="Document"
              hint={kind === 'IDENTITY' ? 'For Aadhaar, upload the masked version that shows only the last 4 digits.' : undefined}
              error={errors.documentType}
            >
              {(control) => (
                <select {...control} name="documentType" defaultValue="">
                  <option value="">Choose a document</option>
                  {Object.entries(documents).map(([value, label]) => (
                    <option key={value} value={value}>
                      {label}
                    </option>
                  ))}
                </select>
              )}
            </Field>
            <Field label="Last 4 characters of the document number" error={errors.documentLast4}>
              {(control) => <input {...control} name="documentLast4" maxLength={4} autoComplete="off" />}
            </Field>
            <Field
              label="File"
              hint="PDF, JPEG or PNG, up to 5 MB. It is stored encrypted and deleted after the review."
              error={errors.file}
            >
              {(control) => <input {...control} type="file" name="file" accept="application/pdf,image/jpeg,image/png" />}
            </Field>
          </>
        )}
      </Form>
    </>
  );
}

export function BankAccountStep({ onboarding, onSaved }: StepProps) {
  const { payout } = onboarding;
  return (
    <>
      {payout && (
        <p className="notice">
          Saved: {payout.bankName}, account {payout.accountNumberMasked}. To change it, enter all details again.
        </p>
      )}
      <Form
        {...CONTINUE}
        validate={validateBankAccount}
        onSubmit={async (data) =>
          onSaved(
            await saveBankAccount({
              accountHolderName: text(data, 'accountHolderName'),
              bankName: text(data, 'bankName'),
              accountNumber: text(data, 'accountNumber'),
              ifsc: text(data, 'ifsc').toUpperCase(),
            }),
          )
        }
      >
        {(errors) => (
          <>
            <Field label="Account holder’s name" error={errors.accountHolderName}>
              {(control) => (
                <input
                  {...control}
                  name="accountHolderName"
                  maxLength={100}
                  defaultValue={payout?.accountHolderName ?? ''}
                />
              )}
            </Field>
            <Field label="Bank" error={errors.bankName}>
              {(control) => <input {...control} name="bankName" maxLength={100} defaultValue={payout?.bankName ?? ''} />}
            </Field>
            <Field
              label="Account number"
              hint="Stored encrypted. Only the last 4 digits are shown again."
              error={errors.accountNumber}
            >
              {(control) => (
                <input {...control} name="accountNumber" inputMode="numeric" maxLength={30} autoComplete="off" />
              )}
            </Field>
            <Field label="IFSC" error={errors.ifsc}>
              {(control) => <input {...control} name="ifsc" maxLength={11} defaultValue={payout?.ifsc ?? ''} />}
            </Field>
          </>
        )}
      </Form>
    </>
  );
}

export function AgreementStep({ onboarding, onSaved }: StepProps) {
  const { currentVersion, upToDate } = onboarding.agreement;
  if (upToDate) return <p className="notice">You have accepted the Host Agreement, version {currentVersion}.</p>;
  return (
    <Form
      submitLabel="Accept and continue"
      pendingLabel="Saving…"
      validate={(data) => ({
        accept: data.has('accept') ? undefined : 'Accept the Host Agreement to become a host.',
      })}
      onSubmit={async () => onSaved(await acceptAgreement(currentVersion))}
    >
      {(errors) => (
        <div>
          <label className={styles.check}>
            <input
              type="checkbox"
              name="accept"
              aria-invalid={Boolean(errors.accept)}
              aria-describedby={errors.accept && 'agreement-error'}
            />
            <span>I accept the EVShare Host Agreement, version {currentVersion}</span>
          </label>
          {errors.accept && (
            <p id="agreement-error" className={styles.error}>
              {errors.accept}
            </p>
          )}
        </div>
      )}
    </Form>
  );
}
