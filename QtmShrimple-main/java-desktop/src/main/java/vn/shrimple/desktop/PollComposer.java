package vn.shrimple.desktop;

import com.fasterxml.jackson.databind.JsonNode;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import static vn.shrimple.desktop.DesktopUi.*;

final class PollComposer extends JDialog {
    private final JTextField question = new JTextField();
    private final JPanel options = panel(new GridLayout(0, 1, 0, 8), PANEL);
    private final List<JTextField> choices = new ArrayList<>();
    private final JCheckBox multiple = new JCheckBox("Cho phép chọn nhiều phương án");
    private final JLabel error = label(" ");
    private final JButton add = button("+ Thêm phương án", this::addOption);
    private final JButton create;
    private final ShrimpleApi api;
    private final String conversationId;
    private final Consumer<JsonNode> onCreated;

    PollComposer(Component parent, ShrimpleApi api, String conversationId, Consumer<JsonNode> onCreated) {
        super(SwingUtilities.getWindowAncestor(parent), "Tạo bình chọn", Dialog.ModalityType.APPLICATION_MODAL);
        this.api = api; this.conversationId = conversationId; this.onCreated = onCreated;
        var content = panel(new BorderLayout(0, 16), PANEL);
        content.setBorder(new EmptyBorder(22, 22, 18, 22));
        var title = label("Tạo cuộc bình chọn"); title.setFont(new Font("SansSerif", Font.BOLD, 20));
        title.setIcon(colorIcon("poll", 32)); title.setIconTextGap(12);
        content.add(title, BorderLayout.NORTH);
        var body = panel(new BorderLayout(0, 14), PANEL);
        var top = panel(new BorderLayout(0, 7), PANEL);
        top.add(label("Câu hỏi (tối đa 250 ký tự)"), BorderLayout.NORTH);
        style(question); top.add(question, BorderLayout.CENTER); body.add(top, BorderLayout.NORTH);
        addOption(); addOption();
        var optionViewport = panel(new BorderLayout(), PANEL); optionViewport.add(options, BorderLayout.NORTH);
        body.add(scroll(optionViewport), BorderLayout.CENTER);
        var bottom = panel(new BorderLayout(0, 8), PANEL);
        bottom.add(add, BorderLayout.NORTH);
        multiple.setOpaque(false); multiple.setForeground(TEXT); multiple.setFont(new Font("SansSerif", Font.PLAIN, 13));
        bottom.add(multiple, BorderLayout.CENTER);
        error.setForeground(new Color(245, 126, 110)); error.setFont(new Font("SansSerif", Font.PLAIN, 12));
        bottom.add(error, BorderLayout.SOUTH); body.add(bottom, BorderLayout.SOUTH);
        content.add(body, BorderLayout.CENTER);
        create = button("Tạo bình chọn", this::submit); create.setBackground(ACCENT); create.setForeground(Color.WHITE);
        var actions = panel(new FlowLayout(FlowLayout.RIGHT, 8, 0), PANEL);
        actions.add(button("Hủy", this::dispose)); actions.add(create);
        content.add(actions, BorderLayout.SOUTH);
        setContentPane(content); setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setMinimumSize(new Dimension(500, 430)); setSize(520, 450); setLocationRelativeTo(parent);
    }

    private void addOption() {
        if (choices.size() >= 10) return;
        var field = new JTextField(); style(field); choices.add(field);
        renderOptions();
    }

    private void renderOptions() {
        options.removeAll();
        for (int index = 0; index < choices.size(); index++) {
            var field = choices.get(index);
            var row = panel(new BorderLayout(8, 0), PANEL);
            row.add(label(Integer.toString(index + 1)), BorderLayout.WEST); row.add(field, BorderLayout.CENTER);
            var remove = button("×", () -> { choices.remove(field); renderOptions(); });
            remove.setEnabled(choices.size() > 2); remove.setToolTipText("Xóa phương án"); row.add(remove, BorderLayout.EAST);
            options.add(row);
        }
        add.setEnabled(choices.size() < 10); options.revalidate(); options.repaint();
    }

    private void submit() {
        List<String> values = choices.stream().map(JTextField::getText).map(String::strip).toList();
        String problem = validate(question.getText(), values);
        if (problem != null) { error.setText(problem); return; }
        var body = ShrimpleApi.object().put("conversationId", conversationId).put("question", question.getText().strip()).put("allowMultiple", multiple.isSelected());
        values.forEach(body.withArray("options")::add);
        setPending(true); error.setText("Đang tạo bình chọn…");
        async(() -> api.request("POST", "/api/messages/poll", body), response -> {
            if (!isDisplayable()) return;
            dispose(); onCreated.accept(response.path("message"));
        }, failure -> {
            if (!isDisplayable()) return;
            setPending(false); error.setText(failure.getMessage());
        });
    }

    static String validate(String question, List<String> options) {
        if (question.strip().isEmpty() || question.strip().length() > 250) return "Câu hỏi cần từ 1 đến 250 ký tự.";
        if (options.size() < 2 || options.size() > 10) return "Cần từ 2 đến 10 phương án.";
        if (options.stream().anyMatch(value -> value.isBlank() || value.strip().length() > 150)) return "Mỗi phương án cần từ 1 đến 150 ký tự.";
        return null;
    }

    private void setPending(boolean pending) {
        enable(getContentPane(), !pending);
        setDefaultCloseOperation(pending ? DO_NOTHING_ON_CLOSE : DISPOSE_ON_CLOSE);
        if (!pending) { renderOptions(); create.setText("Tạo bình chọn"); }
        else create.setText("Đang tạo…");
    }
    private static void enable(Container container, boolean enabled) {
        for (Component component : container.getComponents()) { component.setEnabled(enabled); if (component instanceof Container child) enable(child, enabled); }
    }
    private static void style(JTextField field) {
        field.setFont(ChatEmoji.font(14)); field.setForeground(TEXT); field.setCaretColor(TEXT); field.setBackground(new Color(26, 30, 34));
        field.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(BORDER, 1, true), new EmptyBorder(9, 10, 9, 10)));
    }
}
