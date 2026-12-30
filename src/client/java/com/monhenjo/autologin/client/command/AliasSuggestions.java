package com.monhenjo.autologin.client.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.brigadier.tree.ArgumentCommandNode;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.LiteralCommandNode;
import com.mojang.brigadier.tree.RootCommandNode;
import com.monhenjo.autologin.AutoLogin;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Puts the saved labels into the suggestion popup of the server's own {@code /login},
 * {@code /l}, {@code /register} and {@code /reg} commands.
 *
 * <p>Registering client commands with those names is not enough for the popup: the client
 * command dispatcher merges its children into the server's command tree, which already has
 * those literals. The only place to add suggestions is the argument node itself, so that node is
 * rebuilt with the same name, type and children and a suggestion provider of ours, then swapped
 * into the literal's child maps. Rebuilding alone is not enough: Brigadier's
 * {@code CommandNode#addChild} merges into an existing child instead of replacing it, so the
 * swap drops the old node first. Parsing and execution are untouched - the client only ever
 * uses this tree to show completions, and anything typed is still sent to the server, which
 * parses it with its own copy.
 */
public final class AliasSuggestions {
	private static final String[] VERBS = {"login", "l", "register", "reg"};

	private AliasSuggestions() {
	}

	public static void attach(CommandDispatcher<?> dispatcher, Supplier<List<String>> labels) {
		if (dispatcher == null) {
			return;
		}

		RootCommandNode<?> root = dispatcher.getRoot();

		for (String verb : VERBS) {
			CommandNode<?> node = root.getChild(verb);
			if (!(node instanceof LiteralCommandNode<?> literal)) {
				continue;
			}

			try {
				replaceArguments(literal, labels);
			} catch (RuntimeException | ReflectiveOperationException e) {
				// A plugin can register an argument shape we cannot replace; leave its node alone.
				AutoLogin.LOGGER.debug("autologin: could not add suggestions to /{}: {}", verb, e.toString());
			}
		}
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static void replaceArguments(LiteralCommandNode<?> literal, Supplier<List<String>> labels)
		throws ReflectiveOperationException {
		List<CommandNode> children = new ArrayList<>(literal.getChildren());
		Map<String, CommandNode<?>> childrenMap = nodeMap(literal, "children");
		Map<String, CommandNode<?>> argumentsMap = nodeMap(literal, "arguments");

		for (CommandNode child : children) {
			if (!(child instanceof ArgumentCommandNode argument)) {
				continue;
			}

			SuggestionProvider provider = (context, builder) -> {
				String prefix = builder.getRemaining().toLowerCase(Locale.ROOT);

				for (String label : labels.get()) {
					if (label.toLowerCase(Locale.ROOT).startsWith(prefix)) {
						builder.suggest(label);
					}
				}

				return builder.buildFuture();
			};

			ArgumentCommandNode replacement = new ArgumentCommandNode(
				argument.getName(), argument.getType(), argument.getCommand(), argument.getRequirement(),
				argument.getRedirect(), argument.getRedirectModifier(), argument.isFork(), provider);
			for (CommandNode grandchild : (Iterable<CommandNode>) argument.getChildren()) {
				replacement.addChild(grandchild);
			}

			childrenMap.remove(argument.getName());
			argumentsMap.remove(argument.getName());
			literal.addChild(replacement);
		}
	}

	/**
	 * Brigadier has no public removeChild accessor, and addChild merges into an existing child
	 * rather than replacing it, so the two maps that hold children are reached by reflection to
	 * drop the old argument node before the rebuilt one is added.
	 */
	@SuppressWarnings("unchecked")
	private static Map<String, CommandNode<?>> nodeMap(CommandNode<?> node, String name) throws ReflectiveOperationException {
		Field field = CommandNode.class.getDeclaredField(name);
		field.setAccessible(true);
		return (Map<String, CommandNode<?>>) field.get(node);
	}
}
