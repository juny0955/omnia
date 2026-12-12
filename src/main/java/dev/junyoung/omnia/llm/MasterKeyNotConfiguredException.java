package dev.junyoung.omnia.llm;

public class MasterKeyNotConfiguredException extends IllegalStateException {

	public MasterKeyNotConfiguredException() {
		super("omnia.llm.master-key is not configured");
	}
}
