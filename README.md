# redTiggerBFF

## OTP signup and login

On startup, the app creates an active `ADMIN` account for `business@yaazhtech.com` if that email
does not already exist. Override the address with the `ADMIN_EMAIL` environment variable. The
admin signs in through the same email OTP endpoints as other members and must be able to receive
email using the configured SES setup.

For local development, set each variable separately in the IDE run configuration. `JWT_SECRET`
must be a securely generated secret of at least 32 characters. SES uses the AWS SDK credential
chain, so configure `AWS_ACCESS_KEY_ID` and `AWS_SECRET_ACCESS_KEY` (and `AWS_SESSION_TOKEN` when
using temporary credentials). `DYNAMODB_ACCESS_KEY` and `DYNAMODB_SECRET_KEY` only configure
DynamoDB; they are not used by SES.

New members verify their email before registration:

1. `POST /api/membership/registration-otp` with `{"email":"applicant@example.com"}`.
2. `POST /api/membership/memberRegistration` with the registration fields and `"otp":"123456"`.

Registration creates an active `MEMBER` account without an admin approval step. Fee payment remains
outstanding until it is settled outside the app; an administrator can record a paid year through
`PUT /api/admin/members/{email}/fee`. No payment gateway is currently integrated.

Existing members log in with `POST /api/auth/send-otp` using `{"email":"member@example.com"}`,
then `POST /api/auth/verify-otp` using `{"email":"member@example.com","otp":"123456"}`. Successful
verification returns the existing JWT session response. Password login, activation codes, and
admin approve/reject are not used.

Codes are valid for 10 minutes, allow at most five attempts, and cannot be reused. They are stored
as HMAC hashes in the `RedTigersRegistrationOtps` DynamoDB table. The sender defaults to
`info@yaazhtech.com`; override it with `OTP_FROM_EMAIL` or `APPLICATION_EMAIL_FROM`. The sender
must be verified in SES. SES uses `amazon.aws.region` and the AWS SDK default credential chain;
provide AWS credentials with `ses:SendEmail` permission through the AWS default credential chain.
For local development, set `AWS_ACCESS_KEY_ID` and `AWS_SECRET_ACCESS_KEY` in the IDE run
configuration (also set `AWS_SESSION_TOKEN` when using temporary credentials). The local DynamoDB
dummy credentials are not valid for SES. In SES sandbox mode, recipient addresses must also be
verified. Enable DynamoDB TTL on
`expiresAtEpochSeconds` in deployed environments so expired records are eventually removed.