ALTER TABLE memory.memory DROP CONSTRAINT memory_scope_check;
ALTER TABLE memory.memory ADD CONSTRAINT memory_scope_check CHECK (scope IN ('GLOBAL', 'PROJECT', 'MACHINE'));

ALTER TABLE memory.proposal_output DROP CONSTRAINT proposal_output_scope_check;
ALTER TABLE memory.proposal_output ADD CONSTRAINT proposal_output_scope_check CHECK (scope IN ('GLOBAL', 'PROJECT', 'MACHINE'));
