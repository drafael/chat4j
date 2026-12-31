package com.github.drafael.chat4j.chat;

import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.function.BooleanSupplier;

/** Only a live protocol request can create these controls. Transcript HTML never grants access. */
final class AgentApprovalPanel extends JPanel {
    private CompletableFuture<Boolean> pending;

    AgentApprovalPanel() {
        super(new BorderLayout());
        setVisible(false);
    }

    boolean request(String title, String action, BooleanSupplier current) {
        var result = new CompletableFuture<Boolean>();
        SwingUtilities.invokeLater(() -> {
            if (result.isDone() || pending != null || !current.getAsBoolean()) {
                result.complete(false);
                return;
            }
            pending = result;
            var description = new JTextArea(title + "\n" + action, 5, 40);
            description.setEditable(false);
            description.setCaretPosition(0);
            description.getAccessibleContext().setAccessibleName("Requested operation");
            var deny = new JButton("Deny");
            var allow = new JButton("Allow once");
            deny.addActionListener(e -> result.complete(false));
            allow.addActionListener(e -> result.complete(current.getAsBoolean()));
            var buttons = new JPanel();
            buttons.add(deny);
            buttons.add(allow);
            add(new JLabel("Agent permission required"), BorderLayout.NORTH);
            add(new JScrollPane(description), BorderLayout.CENTER);
            add(buttons, BorderLayout.SOUTH);
            setVisible(true);
            revalidate();
        });
        try {
            return result.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        } catch (ExecutionException e) {
            return false;
        } finally {
            result.complete(false);
            SwingUtilities.invokeLater(() -> {
                if (pending == result) {
                    dismiss();
                }
            });
        }
    }

    void dismiss() {
        if (pending != null) {
            pending.complete(false);
            pending = null;
            setVisible(false);
            removeAll();
        }
    }
}
