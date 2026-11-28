ALTER TABLE quotation_header ADD COLUMN IF NOT EXISTS source_enquiry_id BIGINT;
ALTER TABLE quotation_header ADD COLUMN IF NOT EXISTS source_enquiry_no VARCHAR(64);
CREATE INDEX IF NOT EXISTS idx_quotation_header_source_enquiry ON quotation_header(source_enquiry_id);

UPDATE quotation_header q
SET source_enquiry_id = e.id,
    source_enquiry_no = e.enquiry_no
FROM public_enquiries e
WHERE e.converted_quotation_id = q.id
  AND q.source_enquiry_id IS NULL;
