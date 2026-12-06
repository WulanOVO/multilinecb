package yibo.multilinecb.client.access;

/** Implemented by the concrete command-block edit screens to identify the edited block. */
public interface CommandBlockScreenAccess {
	/** Data pack sub-path: {@code block} or {@code minecart}. */
	String multilinecb$getKind();

	String multilinecb$getTargetId();
}
