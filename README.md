# redTiggerBFF

## OTP signup and login

On startup, the app creates an active `ADMIN` account for `business@yaazhtech.com` if that email
does not already exist. Override the address with `app.admin.email` in the local configuration.
The admin signs in through the same email OTP endpoints as other members and must be able to
receive email using the configured SES setup.

Configuration is in properties files; no IDE environment variables are required.
`src/main/resources/application.properties` is the production configuration. Fill its blank values
with production credentials/settings. SES reads `amazon.ses.accessKey`, `amazon.ses.secretKey`,
and `amazon.ses.region`. DynamoDB reads `amazon.aws.accessKey`, `amazon.aws.secretKey`, and
`amazon.aws.region`. There is only one DynamoDB credential pair; no separate `DYNAMODB_ACCESS_KEY`
or `DYNAMODB_SECRET_KEY` settings are needed. Leave `DYNAMODB_ENDPOINT` blank when using AWS
DynamoDB. `JWT_SECRET` must be a securely generated secret of at least 32 characters.

The IDE run configuration activates the `dev` profile.
`src/main/resources/application-dev.properties` overrides production settings, points DynamoDB to
`http://localhost:8009`, uses dummy local DynamoDB credentials, and supplies a development-only JWT
secret. Add SES credentials to `amazon.ses.accessKey` and `amazon.ses.secretKey` in that file only
when you want to send real SES emails locally. Do not copy production DynamoDB settings over the
local endpoint or commit real credentials/secrets.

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
`info@yaazhtech.com`; change `application.email.from` in the properties file to override it. The sender
must be verified in SES. SES uses `amazon.ses.region` and the configured credentials; grant the
AWS identity `ses:SendEmail` permission. In SES sandbox mode, recipient addresses must also be
verified. Enable DynamoDB TTL on
`expiresAtEpochSeconds` in deployed environments so expired records are eventually removed.