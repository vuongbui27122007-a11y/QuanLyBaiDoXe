package quanlybaidoxe;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.math.BigDecimal;
import java.sql.*;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Vector;

/**
 * Quản lý bãi đỗ xe: xem / thêm / sửa / xóa dữ liệu SQL Server trên JTable.
 * Cần thư viện: mssql-jdbc-xx.x.x.jre11.jar (Libraries -> Classpath).
 */
public class QuanLyBaiDoXe extends JFrame {

    // ====== SỬA 3 DÒNG NÀY CHO ĐÚNG MÁY CỦA BẠN ======
    static final String URL =
            "jdbc:sqlserver://localhost:1433;databaseName=QuanLyBaiDoXe;"
          + "encrypt=true;trustServerCertificate=true";
    static final String USER = "sa";
    static final String PASS = "123456";
    // =================================================

    /** Định dạng ngày giờ hiển thị và nhập vào, ví dụ 2026-12-04 08:30:00 */
    static final String FMT_NGAYGIO = "yyyy-MM-dd HH:mm:ss";

    /** Trong bảng LUOTDO, các cột này là khóa ngoại -> hiện ô chọn (ComboBox). */
    static final Map<String, String> KHOA_NGOAI = Map.of(
            "MANV", "NHANVIEN",
            "MAKH", "KHACHHANG",
            "MALOAI", "LOAIXE",
            "MAVITRI", "VITRIDO");

    public QuanLyBaiDoXe(String tenNhanVien) {
        setTitle("Quản lý bãi đỗ xe - " + tenNhanVien);
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setSize(1050, 650);
        setLocationRelativeTo(null);

        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab("Nhân viên",  new BangDuLieu("NHANVIEN"));
        tabs.addTab("Khách hàng", new BangDuLieu("KHACHHANG"));
        tabs.addTab("Loại xe",    new BangDuLieu("LOAIXE"));
        tabs.addTab("Vị trí đỗ",  new BangDuLieu("VITRIDO"));
        tabs.addTab("Lượt đỗ",    new BangDuLieu("LUOTDO"));

        // Mỗi lần chuyển tab thì tải lại dữ liệu mới nhất
        tabs.addChangeListener(e ->
                ((BangDuLieu) tabs.getSelectedComponent()).taiLai());

        // Thanh trên cùng: lời chào + nút Đăng xuất
        JPanel dau = new JPanel(new BorderLayout());
        dau.setBorder(BorderFactory.createEmptyBorder(6, 10, 6, 10));
        dau.add(new JLabel("Xin chào, " + tenNhanVien), BorderLayout.WEST);
        JButton btDangXuat = new JButton("Đăng xuất");
        btDangXuat.addActionListener(e -> {
            new DangNhapFrame().setVisible(true);
            dispose();
        });
        dau.add(btDangXuat, BorderLayout.EAST);

        add(dau, BorderLayout.NORTH);
        add(tabs, BorderLayout.CENTER);
    }

    static Connection ketNoi() throws SQLException {
        return DriverManager.getConnection(URL, USER, PASS);
    }

    /** Chuyển chuỗi "yyyy-MM-dd HH:mm[:ss]" (hoặc chỉ ngày) thành Timestamp. */
    static Timestamp parseTimestamp(String s) {
        s = s.trim();
        if (s.length() == 10) s += " 00:00:00";
        else if (s.length() == 16) s += ":00";
        return Timestamp.valueOf(s); // sai định dạng sẽ ném IllegalArgumentException
    }

    /** Gán giá trị (dạng chuỗi) vào PreparedStatement theo đúng kiểu cột SQL. */
    static void datThamSo(PreparedStatement ps, int idx, int kieu, String s)
            throws SQLException {
        if (s == null || s.isEmpty()) {
            ps.setNull(idx, kieu);
            return;
        }
        switch (kieu) {
            case Types.TINYINT:
            case Types.SMALLINT:
            case Types.INTEGER:
            case Types.BIGINT:
                ps.setLong(idx, Long.parseLong(s.trim()));
                break;
            case Types.DECIMAL:
            case Types.NUMERIC:
            case Types.FLOAT:
            case Types.REAL:
            case Types.DOUBLE:
                ps.setBigDecimal(idx, new BigDecimal(s.trim()));
                break;
            case Types.BIT:
            case Types.BOOLEAN:
                ps.setBoolean(idx, s.trim().equals("1") || s.trim().equalsIgnoreCase("true"));
                break;
            case Types.TIMESTAMP:
                ps.setTimestamp(idx, parseTimestamp(s));
                break;
            case Types.DATE:
                ps.setDate(idx, java.sql.Date.valueOf(s.trim()));
                break;
            case Types.TIME:
                ps.setTime(idx, Time.valueOf(s.trim()));
                break;
            default:
                ps.setString(idx, s);
        }
    }

    /** Đọc một ô dữ liệu; ngày giờ được định dạng đầy đủ như bên SQL. */
    static Object layGiaTri(ResultSet rs, int i, int kieu, SimpleDateFormat f)
            throws SQLException {
        if (kieu == Types.TIMESTAMP) {
            Timestamp ts = rs.getTimestamp(i);
            return ts == null ? null : f.format(ts);
        }
        if (kieu == Types.TIME) {
            Time t = rs.getTime(i);
            return t == null ? null : t.toString();
        }
        if (kieu == Types.DATE) {
            java.sql.Date d = rs.getDate(i);
            return d == null ? null : d.toString();
        }
        return rs.getObject(i);
    }

    // =====================================================================
    // Một mục trong ComboBox: hiện "mã - tên", giá trị thật là mã
    // =====================================================================
    static class Item {
        final String ma, ten;

        Item(String ma, String ten) {
            this.ma = ma == null ? "" : ma;
            this.ten = ten == null ? "" : ten;
        }

        @Override
        public String toString() {
            if (ma.isEmpty()) return "(không chọn)";
            return ten.isEmpty() ? ma : ma + " - " + ten;
        }
    }

    // =====================================================================
    // Một ô nhập liệu tương ứng với một cột của bảng
    // =====================================================================
    static class CotInput {
        final String ten;
        final int kieu;
        final boolean tuTang;
        final String bangCha;          // khác null nếu là khóa ngoại (ComboBox)
        final JTextField tf;
        final JComboBox<Item> cb;

        CotInput(String ten, int kieu, boolean tuTang, String bangCha) {
            this.ten = ten;
            this.kieu = kieu;
            this.tuTang = tuTang;
            this.bangCha = bangCha;
            if (bangCha != null) {
                cb = new JComboBox<>();
                tf = null;
            } else {
                tf = new JTextField();
                cb = null;
            }
        }

        String lay() {
            if (cb != null) {
                Item it = (Item) cb.getSelectedItem();
                return it == null ? "" : it.ma;
            }
            return tf.getText().trim();
        }

        void dat(String s) {
            if (s == null) s = "";
            if (cb != null) {
                for (int i = 0; i < cb.getItemCount(); i++) {
                    if (cb.getItemAt(i).ma.equals(s)) {
                        cb.setSelectedIndex(i);
                        return;
                    }
                }
                if (cb.getItemCount() > 0) cb.setSelectedIndex(0);
            } else {
                tf.setText(s);
            }
        }

        void batTat(boolean b) {
            if (cb != null) cb.setEnabled(b);
            else tf.setEnabled(b);
        }

        void napLai(List<Item> ds) {
            String cu = lay();
            cb.removeAllItems();
            cb.addItem(new Item("", ""));
            for (Item it : ds) cb.addItem(it);
            dat(cu);
        }

        JComponent giaoDien() {
            if (cb != null) return cb;
            if (kieu == Types.TIMESTAMP) {
                JPanel p = new JPanel(new BorderLayout(4, 0));
                JButton bt = new JButton("Bây giờ");
                bt.setMargin(new Insets(1, 6, 1, 6));
                bt.addActionListener(e -> tf.setText(
                        new SimpleDateFormat(FMT_NGAYGIO).format(new java.util.Date())));
                p.add(tf, BorderLayout.CENTER);
                p.add(bt, BorderLayout.EAST);
                return p;
            }
            if (tuTang) tf.setToolTipText("Tự động tăng, không cần nhập");
            return tf;
        }
    }

    // =====================================================================
    // Một tab: bảng dữ liệu + form nhập + nút Thêm/Sửa/Xóa
    // =====================================================================
    static class BangDuLieu extends JPanel {

        private final String tenBang;
        private final DefaultTableModel model = new DefaultTableModel() {
            @Override
            public boolean isCellEditable(int row, int col) {
                return false;
            }
        };
        private final JTable table = new JTable(model);
        private final List<CotInput> cacCot = new ArrayList<>();
        private String khoaGoc = null; // khóa chính của dòng đang chọn

        BangDuLieu(String tenBang) {
            super(new BorderLayout(6, 6));
            this.tenBang = tenBang;
            setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

            table.setRowHeight(24);
            table.setAutoCreateRowSorter(true);
            table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
            table.getSelectionModel().addListSelectionListener(e -> {
                if (!e.getValueIsAdjusting()) doDongDuocChon();
            });
            add(new JScrollPane(table), BorderLayout.CENTER);

            taoCot();
            add(taoFormNhap(), BorderLayout.SOUTH);
            taiLai();
        }

        // ---------- đọc cấu trúc bảng để tạo ô nhập ----------
        private void taoCot() {
            try (Connection con = ketNoi();
                 Statement st = con.createStatement();
                 ResultSet rs = st.executeQuery("SELECT * FROM " + tenBang + " WHERE 1 = 0")) {
                ResultSetMetaData m = rs.getMetaData();
                for (int i = 1; i <= m.getColumnCount(); i++) {
                    String ten = m.getColumnName(i);
                    String bangCha = tenBang.equals("LUOTDO")
                            ? KHOA_NGOAI.get(ten.toUpperCase()) : null;
                    cacCot.add(new CotInput(ten, m.getColumnType(i),
                            m.isAutoIncrement(i), bangCha));
                }
            } catch (SQLException e) {
                e.printStackTrace();
            }
        }

        private JPanel taoFormNhap() {
            JPanel form = new JPanel(new GridLayout(0, 4, 8, 6));
            for (CotInput c : cacCot) {
                form.add(new JLabel(c.ten + ":"));
                form.add(c.giaoDien());
                c.batTat(!c.tuTang);
            }

            JButton btThem = new JButton("Thêm");
            JButton btSua = new JButton("Sửa");
            JButton btXoa = new JButton("Xóa");
            JButton btMoi = new JButton("Làm mới");
            btThem.addActionListener(e -> them());
            btSua.addActionListener(e -> sua());
            btXoa.addActionListener(e -> xoa());
            btMoi.addActionListener(e -> lamMoiForm());

            JPanel nut = new JPanel(new FlowLayout(FlowLayout.CENTER, 10, 4));
            nut.add(btThem);
            nut.add(btSua);
            nut.add(btXoa);
            nut.add(btMoi);

            JPanel south = new JPanel(new BorderLayout(0, 6));
            south.add(form, BorderLayout.NORTH);
            south.add(nut, BorderLayout.CENTER);
            return south;
        }

        // ---------- tải dữ liệu lên JTable ----------
        void taiLai() {
            model.setRowCount(0);
            model.setColumnCount(0);
            try (Connection con = ketNoi();
                 Statement st = con.createStatement();
                 ResultSet rs = st.executeQuery("SELECT * FROM " + tenBang)) {

                ResultSetMetaData m = rs.getMetaData();
                int soCot = m.getColumnCount();
                for (int i = 1; i <= soCot; i++) {
                    model.addColumn(m.getColumnLabel(i));
                }
                SimpleDateFormat f = new SimpleDateFormat(FMT_NGAYGIO);
                while (rs.next()) {
                    Vector<Object> dong = new Vector<>();
                    for (int i = 1; i <= soCot; i++) {
                        dong.add(layGiaTri(rs, i, m.getColumnType(i), f));
                    }
                    model.addRow(dong);
                }

                // nạp lại danh sách cho các ô chọn khóa ngoại
                for (CotInput c : cacCot) {
                    if (c.cb != null) c.napLai(layDanhSach(con, c.bangCha));
                }
            } catch (SQLException e) {
                loi(e);
            }
            lamMoiForm();
        }

        private List<Item> layDanhSach(Connection con, String bang) throws SQLException {
            List<Item> ds = new ArrayList<>();
            try (Statement st = con.createStatement();
                 ResultSet rs = st.executeQuery("SELECT * FROM " + bang)) {
                int n = rs.getMetaData().getColumnCount();
                while (rs.next()) {
                    ds.add(new Item(rs.getString(1), n >= 2 ? rs.getString(2) : ""));
                }
            }
            return ds;
        }

        // ---------- bấm vào một dòng: đổ dữ liệu lên form ----------
        private void doDongDuocChon() {
            int r = table.getSelectedRow();
            if (r < 0) return;
            int mr = table.convertRowIndexToModel(r);
            for (int i = 0; i < cacCot.size() && i < model.getColumnCount(); i++) {
                Object v = model.getValueAt(mr, i);
                cacCot.get(i).dat(v == null ? "" : v.toString());
            }
            if (!cacCot.isEmpty()) {
                khoaGoc = cacCot.get(0).lay();
                cacCot.get(0).batTat(false); // không cho sửa khóa chính của dòng đã có
            }
        }

        private void lamMoiForm() {
            table.clearSelection();
            khoaGoc = null;
            for (CotInput c : cacCot) {
                c.dat("");
                c.batTat(!c.tuTang);
            }
        }

        // ---------- THÊM ----------
        private void them() {
            if (cacCot.isEmpty()) return;
            if (khoaGoc != null) {
                thongBao("Bạn đang chọn một dòng có sẵn.\nBấm \"Làm mới\" rồi nhập dòng mới trước khi bấm Thêm.");
                return;
            }
            CotInput khoa = cacCot.get(0);
            if (!khoa.tuTang && khoa.lay().isEmpty()) {
                thongBao("Vui lòng nhập " + khoa.ten + ".");
                return;
            }
            if (!tinhTien()) return;

            // chỉ đưa vào các ô có nhập (ô trống dùng giá trị mặc định / NULL)
            List<CotInput> dung = new ArrayList<>();
            for (CotInput c : cacCot) {
                if (!c.tuTang && !c.lay().isEmpty()) dung.add(c);
            }
            if (dung.isEmpty()) {
                thongBao("Chưa nhập dữ liệu nào.");
                return;
            }
            StringBuilder cot = new StringBuilder(), hoi = new StringBuilder();
            for (CotInput c : dung) {
                if (cot.length() > 0) {
                    cot.append(", ");
                    hoi.append(", ");
                }
                cot.append(c.ten);
                hoi.append("?");
            }
            String sql = "INSERT INTO " + tenBang + " (" + cot + ") VALUES (" + hoi + ")";

            try (Connection con = ketNoi();
                 PreparedStatement ps = con.prepareStatement(sql)) {
                int i = 1;
                for (CotInput c : dung) datThamSo(ps, i++, c.kieu, c.lay());
                ps.executeUpdate();
            } catch (SQLException | IllegalArgumentException e) {
                loi(e);
                return;
            }
            taiLai();
            thongBao("Đã thêm dữ liệu.");
        }

        // ---------- SỬA ----------
        private void sua() {
            if (cacCot.isEmpty()) return;
            if (khoaGoc == null) {
                thongBao("Hãy bấm chọn một dòng trong bảng để sửa.");
                return;
            }
            if (!tinhTien()) return;

            List<CotInput> capNhat = new ArrayList<>();
            for (int i = 1; i < cacCot.size(); i++) {
                if (!cacCot.get(i).tuTang) capNhat.add(cacCot.get(i));
            }
            if (capNhat.isEmpty()) {
                thongBao("Bảng này không có cột nào để sửa.");
                return;
            }
            StringBuilder set = new StringBuilder();
            for (CotInput c : capNhat) {
                if (set.length() > 0) set.append(", ");
                set.append(c.ten).append(" = ?");
            }
            CotInput khoa = cacCot.get(0);
            String sql = "UPDATE " + tenBang + " SET " + set + " WHERE " + khoa.ten + " = ?";

            try (Connection con = ketNoi();
                 PreparedStatement ps = con.prepareStatement(sql)) {
                int i = 1;
                for (CotInput c : capNhat) datThamSo(ps, i++, c.kieu, c.lay());
                datThamSo(ps, i, khoa.kieu, khoaGoc);
                ps.executeUpdate();
            } catch (SQLException | IllegalArgumentException e) {
                loi(e);
                return;
            }
            taiLai();
            thongBao("Đã cập nhật dữ liệu.");
        }

        // ---------- XÓA ----------
        private void xoa() {
            if (cacCot.isEmpty()) return;
            if (khoaGoc == null) {
                thongBao("Hãy bấm chọn một dòng trong bảng để xóa.");
                return;
            }
            CotInput khoa = cacCot.get(0);
            int kq = JOptionPane.showConfirmDialog(this,
                    "Bạn có chắc muốn xóa dòng có " + khoa.ten + " = " + khoaGoc + " không?",
                    "Xác nhận xóa", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
            if (kq != JOptionPane.YES_OPTION) return;

            String sql = "DELETE FROM " + tenBang + " WHERE " + khoa.ten + " = ?";
            try (Connection con = ketNoi();
                 PreparedStatement ps = con.prepareStatement(sql)) {
                datThamSo(ps, 1, khoa.kieu, khoaGoc);
                ps.executeUpdate();
            } catch (SQLException | IllegalArgumentException e) {
                loi(e);
                return;
            }
            taiLai();
            thongBao("Đã xóa.");
        }

        // ---------- tự tính tiền cho bảng LUOTDO ----------
        private CotInput timCot(String ten) {
            for (CotInput c : cacCot) {
                if (c.ten.equalsIgnoreCase(ten)) return c;
            }
            return null;
        }

        /**
         * Bảng LUOTDO: nếu có giờ vào + giờ ra + loại xe thì
         * ThanhTien = số giờ (làm tròn lên, tối thiểu 1) x GiaTheoGio.
         * Trả về false nếu giờ ra nhỏ hơn giờ vào.
         */
        private boolean tinhTien() {
            if (!tenBang.equals("LUOTDO")) return true;
            CotInput gioVao = timCot("GioVao"), gioRa = timCot("GioRa");
            CotInput tien = timCot("ThanhTien"), loai = timCot("MaLoai");
            if (gioVao == null || gioRa == null || tien == null || loai == null) return true;
            if (gioVao.lay().isEmpty() || gioRa.lay().isEmpty() || loai.lay().isEmpty()) {
                return true;
            }
            Timestamp vao, ra;
            try {
                vao = parseTimestamp(gioVao.lay());
                ra = parseTimestamp(gioRa.lay());
            } catch (IllegalArgumentException e) {
                return true; // sai định dạng: sẽ báo lỗi khi lưu
            }
            if (ra.before(vao)) {
                thongBao("Giờ ra phải sau giờ vào.");
                return false;
            }
            try (Connection con = ketNoi();
                 PreparedStatement ps = con.prepareStatement(
                         "SELECT GiaTheoGio FROM LOAIXE WHERE MaLoai = ?")) {
                datThamSo(ps, 1, loai.kieu, loai.lay());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next() && rs.getBigDecimal(1) != null) {
                        long ms = ra.getTime() - vao.getTime();
                        long gio = Math.max(1, (ms + 3_599_999L) / 3_600_000L);
                        BigDecimal tong = rs.getBigDecimal(1).multiply(BigDecimal.valueOf(gio));
                        tien.dat(tong.stripTrailingZeros().toPlainString());
                    }
                }
            } catch (SQLException | IllegalArgumentException e) {
                // không tính được thì để người dùng tự nhập tiền
            }
            return true;
        }

        // ---------- hộp thoại ----------
        private void thongBao(String s) {
            JOptionPane.showMessageDialog(this, s);
        }

        private void loi(Exception e) {
            String msg;
            if (e instanceof SQLException) {
                int ma = ((SQLException) e).getErrorCode();
                if (ma == 547) {
                    msg = "Không thực hiện được vì dữ liệu này đang liên quan tới bảng khác\n"
                        + "(ví dụ khách/xe/vị trí đang được dùng trong Lượt đỗ).";
                } else if (ma == 2627 || ma == 2601) {
                    msg = "Mã này đã tồn tại, hãy nhập mã khác.";
                } else {
                    msg = "Lỗi cơ sở dữ liệu:\n" + e.getMessage();
                }
            } else {
                msg = "Dữ liệu nhập sai định dạng.\n"
                    + "Số: chỉ nhập chữ số. Ngày giờ: dạng " + FMT_NGAYGIO
                    + " (hoặc bấm nút \"Bây giờ\").";
            }
            JOptionPane.showMessageDialog(this, msg, "Lỗi", JOptionPane.ERROR_MESSAGE);
            e.printStackTrace();
        }
    }

    // =====================================================================
    // Màn hình đăng nhập: kiểm tra TaiKhoan / MatKhau trong bảng NHANVIEN
    // =====================================================================
    static class DangNhapFrame extends JFrame {

        private final JTextField tfTaiKhoan = new JTextField(18);
        private final JPasswordField pfMatKhau = new JPasswordField(18);

        DangNhapFrame() {
            setTitle("Đăng nhập - Quản lý bãi đỗ xe");
            setDefaultCloseOperation(EXIT_ON_CLOSE);

            JLabel tieuDe = new JLabel("ĐĂNG NHẬP", SwingConstants.CENTER);
            tieuDe.setFont(tieuDe.getFont().deriveFont(Font.BOLD, 20f));

            JPanel form = new JPanel(new GridBagLayout());
            GridBagConstraints g = new GridBagConstraints();
            g.insets = new Insets(6, 6, 6, 6);
            g.fill = GridBagConstraints.HORIZONTAL;
            g.gridx = 0; g.gridy = 0; form.add(new JLabel("Tài khoản:"), g);
            g.gridx = 1;              form.add(tfTaiKhoan, g);
            g.gridx = 0; g.gridy = 1; form.add(new JLabel("Mật khẩu:"), g);
            g.gridx = 1;              form.add(pfMatKhau, g);

            JButton btDangNhap = new JButton("Đăng nhập");
            JButton btThoat = new JButton("Thoát");
            btDangNhap.addActionListener(e -> dangNhap());
            btThoat.addActionListener(e -> System.exit(0));

            JPanel nut = new JPanel(new FlowLayout(FlowLayout.CENTER, 10, 6));
            nut.add(btDangNhap);
            nut.add(btThoat);

            JPanel root = new JPanel(new BorderLayout(0, 8));
            root.setBorder(BorderFactory.createEmptyBorder(16, 20, 12, 20));
            root.add(tieuDe, BorderLayout.NORTH);
            root.add(form, BorderLayout.CENTER);
            root.add(nut, BorderLayout.SOUTH);
            setContentPane(root);

            getRootPane().setDefaultButton(btDangNhap); // bấm Enter = Đăng nhập
            pack();
            setResizable(false);
            setLocationRelativeTo(null);
        }

        private void dangNhap() {
            String tk = tfTaiKhoan.getText().trim();
            String mk = new String(pfMatKhau.getPassword());
            if (tk.isEmpty() || mk.isEmpty()) {
                JOptionPane.showMessageDialog(this, "Vui lòng nhập tài khoản và mật khẩu.");
                return;
            }
            try (Connection con = ketNoi();
                 PreparedStatement ps = con.prepareStatement(
                         "SELECT TenNV, MatKhau FROM NHANVIEN WHERE TaiKhoan = ?")) {
                ps.setString(1, tk);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        String matKhauDB = rs.getString("MatKhau");
                        // so sánh mật khẩu chính xác (phân biệt hoa thường)
                        if (matKhauDB != null && matKhauDB.trim().equals(mk)) {
                            String ten = rs.getString("TenNV");
                            new QuanLyBaiDoXe(ten == null ? tk : ten.trim()).setVisible(true);
                            dispose();
                            return;
                        }
                    }
                }
                JOptionPane.showMessageDialog(this, "Sai tài khoản hoặc mật khẩu.",
                        "Đăng nhập thất bại", JOptionPane.ERROR_MESSAGE);
                pfMatKhau.setText("");
                pfMatKhau.requestFocus();
            } catch (SQLException e) {
                JOptionPane.showMessageDialog(this,
                        "Không kết nối được cơ sở dữ liệu:\n" + e.getMessage(),
                        "Lỗi", JOptionPane.ERROR_MESSAGE);
                e.printStackTrace();
            }
        }
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new DangNhapFrame().setVisible(true));
    }
}