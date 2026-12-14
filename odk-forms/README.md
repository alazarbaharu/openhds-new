# Correction forms for ODK Aggregate

These three forms work the same way as the other OpenHDS forms (location registration, visit, and so on).

| Form | Form ID | Opened from |
|---|---|---|
| Individual correction | individual_correction | Correct data › Person |
| Location correction | location_correction | Correct data › House |
| Social group correction | socialgroup_correction | Correct data › Social group |
| Consent | consent | Record consent (field worker menu) |

## Upload to ODK Aggregate
1. In ODK Aggregate, go to Form Management › Add New Form.
2. Upload the `.xml` file (Aggregate takes XForm XML, not .xlsx).
3. Do this for all three forms.

## On the tablet
Supervisor › Forms › Blank forms › On the form server › Download the three forms.
A downloaded form replaces the built-in copy with the same form ID, just like the census forms.

## Editing
Edit the `.xlsx` (labels in English, Amharic, Afaan Oromoo, Tigrinya; Oromo and Tigrinya are AI drafts for translators to check),
then convert it to XML with pyxform (`xls2xform form.xlsx form.xml`) or https://getodk.org/xlsform/ and upload again with a higher version in the settings sheet.
Keep the form IDs and the field names (openhds/..., firstName, locationName, gps, groupName, groupHeadId, reason, processedByMirth):
the tablet fills the openhds fields and the web app reads the rest.

## What the web app does with them
The ODK data migration reads new submissions (PROCESSED_BY_MIRTH empty or 0), checks them, writes the corrected values to OpenHDS,
and marks them 1 (written) or 2 (rejected, with the reason in the migration log).

## Consent form
`consent.xlsx` records a person's answer (given, refused, withdrawn) for a study, who answered, and either an on-screen
signature (`signature`, appearance signature) or a photo of a thumbprint on the paper sheet (`thumbprint`, with a witness).
The images go to ODK Aggregate as normal attachments. Keep the form ID `consent` and the field names: the web app's
ODK data migration reads CONSENT_CORE and the CONSENT_SIGNATURE / CONSENT_THUMBPRINT image tables into its consent records.
