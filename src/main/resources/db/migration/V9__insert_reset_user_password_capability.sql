-- Insert new capability
INSERT INTO capabilities (name, description)
VALUES ('RESET_USER_PASSWORD', 'Reset the password of another user; a new temporary password is sent to the user by email');

-- Assign RESET_USER_PASSWORD to ADMIN
INSERT INTO roles_capabilities (role_id, capability_id)
SELECT r.id, c.id
FROM roles r
         CROSS JOIN capabilities c
WHERE r.name = 'ADMIN'
  AND c.name = 'RESET_USER_PASSWORD';