-- Online & WhatsApp user registration approval action tokens
CREATE TABLE IF NOT EXISTS registration_approval_action (
    id BIGSERIAL PRIMARY KEY,
    registration_id BIGINT NOT NULL REFERENCES registration_request(id) ON DELETE CASCADE,
    token_hash VARCHAR(128) NOT NULL UNIQUE,
    recipient_user_id INT REFERENCES users(id) ON DELETE SET NULL,
    expires_at TIMESTAMP NOT NULL,
    used_at TIMESTAMP,
    used_action VARCHAR(32),
    acted_by_user_id INT,
    acted_by_name VARCHAR(120),
    acted_channel VARCHAR(32),
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_reg_approval_action_reg ON registration_approval_action(registration_id);
CREATE INDEX IF NOT EXISTS idx_reg_approval_action_expires ON registration_approval_action(expires_at);
