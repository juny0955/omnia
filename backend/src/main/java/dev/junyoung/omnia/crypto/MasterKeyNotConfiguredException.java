package dev.junyoung.omnia.crypto;

public class MasterKeyNotConfiguredException extends IllegalStateException {

	public MasterKeyNotConfiguredException() {
		super("omnia.llm.master-key is not configured");
	}
}
