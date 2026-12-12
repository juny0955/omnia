package dev.junyoung.omnia.llm.internal.crypto;

public class MasterKeyNotConfiguredException extends IllegalStateException {

	public MasterKeyNotConfiguredException() {
		super("omnia.llm.master-key is not configured");
	}
}
