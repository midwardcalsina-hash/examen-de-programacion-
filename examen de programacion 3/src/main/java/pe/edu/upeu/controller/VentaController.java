package pe.edu.upeu.controller;

import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.control.cell.PropertyValueFactory;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Modality;
import javafx.stage.Stage;
import pe.edu.upeu.components.comprob.ComprobantePdfService;
import pe.edu.upeu.components.comprob.ComprobanteView;
import pe.edu.upeu.dto.comprobante.Comprobante;
import pe.edu.upeu.dto.comprobante.ItemComprobante;
import pe.edu.upeu.model.Cliente;
import pe.edu.upeu.model.Producto;
import pe.edu.upeu.model.Usuario;
import pe.edu.upeu.model.Venta;
import pe.edu.upeu.model.VentaDetalle;
import pe.edu.upeu.repository.VentaDetalleRepository;
import pe.edu.upeu.service.IClienteService;
import pe.edu.upeu.service.IProductoService;
import pe.edu.upeu.service.IUsuarioService;
import pe.edu.upeu.service.IVentaDetalleService;
import pe.edu.upeu.service.IVentaService;

import java.io.File;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

public class VentaController {

    @FXML private TableView<Venta> tblVenta;
    @FXML private TableColumn<Venta, String> colIdVenta;
    @FXML private TableColumn<Venta, String> colCliente;
    @FXML private TableColumn<Venta, LocalDate> colFecha;
    @FXML private TableColumn<Venta, Double> colNetoTotal;
    @FXML private TableColumn<Venta, Double> colIgv;
    @FXML private TableColumn<Venta, Double> colPrecioTotal;

    @FXML private TextField txtIdVenta;
    @FXML private DatePicker dpFechaVenta;
    @FXML private TextField txtCliente;
    @FXML private Button btnBuscarCliente;
    @FXML private TextField txtNetoTotal;
    @FXML private TextField txtIgv;
    @FXML private TextField txtPrecioTotal;

    // --- Sección de productos de la venta ---
    @FXML private TextField txtProducto;
    @FXML private Button btnBuscarProducto;
    @FXML private TextField txtPrecioUnitario;
    @FXML private TextField txtCantidad;

    @FXML private TableView<VentaDetalle> tblDetalleVenta;
    @FXML private TableColumn<VentaDetalle, String> colDetProducto;
    @FXML private TableColumn<VentaDetalle, Double> colDetPrecio;
    @FXML private TableColumn<VentaDetalle, Integer> colDetCantidad;
    @FXML private TableColumn<VentaDetalle, Double> colDetSubtotal;
    @FXML private TableColumn<VentaDetalle, Void> colDetAccion;

    private final IVentaService ventaService;
    private final IClienteService clienteService;
    private final IUsuarioService usuarioService;
    private final IProductoService productoService;
    private final IVentaDetalleService ventaDetalleService;
    private final VentaDetalleRepository ventaDetalleRepository = new VentaDetalleRepository();

    private ObservableList<Venta> lista = FXCollections.observableArrayList();
    private ObservableList<VentaDetalle> detalleItems = FXCollections.observableArrayList();

    private Cliente clienteSeleccionado;
    private Producto productoSeleccionado;

    public VentaController(IVentaService ventaService,
                           IClienteService clienteService,
                           IUsuarioService usuarioService,
                           IProductoService productoService,
                           IVentaDetalleService ventaDetalleService) {
        this.ventaService = ventaService;
        this.clienteService = clienteService;
        this.usuarioService = usuarioService;
        this.productoService = productoService;
        this.ventaDetalleService = ventaDetalleService;
    }

    @FXML
    public void initialize() {
        colIdVenta.setCellValueFactory(new PropertyValueFactory<>("idVenta"));
        colFecha.setCellValueFactory(new PropertyValueFactory<>("fechaVenta"));
        colNetoTotal.setCellValueFactory(new PropertyValueFactory<>("netoTotal"));
        colIgv.setCellValueFactory(new PropertyValueFactory<>("igv"));
        colPrecioTotal.setCellValueFactory(new PropertyValueFactory<>("precioTotal"));

        // Mostrar nombre del cliente en la tabla
        colCliente.setCellValueFactory(cellData -> new SimpleStringProperty(cellData.getValue().getDniCliente().getNombre()));

        // --- Tabla de detalle (productos agregados a la venta actual) ---
        colDetProducto.setCellValueFactory(cd -> new SimpleStringProperty(cd.getValue().getIdProducto().getNombre()));
        colDetPrecio.setCellValueFactory(new PropertyValueFactory<>("precioUni"));
        colDetCantidad.setCellValueFactory(new PropertyValueFactory<>("cantidad"));
        colDetSubtotal.setCellValueFactory(new PropertyValueFactory<>("netoTotal"));

        colDetAccion.setCellFactory(col -> new TableCell<>() {
            private final Button btnQuitar = new Button("🗑");
            {
                btnQuitar.setStyle("-fx-background-color: #7f1d1d; -fx-text-fill: white; -fx-cursor: hand; -fx-background-radius: 4;");
                btnQuitar.setOnAction(e -> {
                    VentaDetalle item = getTableView().getItems().get(getIndex());
                    detalleItems.remove(item);
                    recalcularTotales();
                });
            }
            @Override
            protected void updateItem(Void item, boolean empty) {
                super.updateItem(item, empty);
                setGraphic(empty ? null : btnQuitar);
            }
        });

        tblDetalleVenta.setItems(detalleItems);

        // Fecha de venta automática (fecha de hoy) al abrir la pantalla
        dpFechaVenta.setValue(LocalDate.now());

        cargarDatos();

        // Rellenar formulario al seleccionar tabla
        tblVenta.getSelectionModel().selectedItemProperty().addListener((obs, old, sel) -> {
            if (sel != null) {
                txtIdVenta.setText(sel.getIdVenta());
                dpFechaVenta.setValue(sel.getFechaVenta());

                clienteSeleccionado = sel.getDniCliente();
                txtCliente.setText(clienteSeleccionado.getDni() + " - " + clienteSeleccionado.getNombre());

                detalleItems.setAll(ventaDetalleRepository.findByIdVenta(sel.getIdVenta()));
                recalcularTotales();
            }
        });
    }

    /** Recalcula Neto / IGV / Total en base a los productos agregados a la venta. */
    private void recalcularTotales() {
        double neto = detalleItems.stream().mapToDouble(VentaDetalle::getNetoTotal).sum();
        double igv = neto * 0.18;
        double total = neto; // Precio Total = Neto Total (no se suma el IGV)

        txtNetoTotal.setText(String.format(Locale.US, "%.2f", neto));
        txtIgv.setText(String.format(Locale.US, "%.2f", igv));
        txtPrecioTotal.setText(String.format(Locale.US, "%.2f", total));
    }

    private void cargarDatos() {
        lista.setAll(ventaService.findAll());
        tblVenta.setItems(lista);
        tblVenta.refresh();
    }

    // ============================================================
    //  BÚSQUEDA DE CLIENTE (lupa)
    // ============================================================
    @FXML
    private void buscarCliente() {
        List<Cliente> clientes = clienteService.findAll();
        Cliente sel = buscarEntidad(
                "Buscar Cliente",
                clientes,
                new String[]{"DNI", "Nombre", "Dirección", "Celular"},
                List.of(
                        Cliente::getDni,
                        Cliente::getNombre,
                        c -> c.getDireccion() == null ? "" : c.getDireccion(),
                        c -> c.getCelular() == null ? "" : c.getCelular()
                ),
                c -> c.getDni() + " " + c.getNombre()
        );
        if (sel != null) {
            clienteSeleccionado = sel;
            txtCliente.setText(sel.getDni() + " - " + sel.getNombre());
        }
    }

    // ============================================================
    //  BÚSQUEDA DE PRODUCTO (lupa) + PRECIO
    // ============================================================
    @FXML
    private void buscarProducto() {
        List<Producto> productos = productoService.findAll();
        Producto sel = buscarEntidad(
                "Buscar Producto",
                productos,
                new String[]{"Código", "Nombre", "Precio", "Stock", "Talla", "Color"},
                List.of(
                        Producto::getIdProducto,
                        Producto::getNombre,
                        p -> String.format(Locale.US, "%.2f", p.getPreUnitario()),
                        p -> String.valueOf(p.getStock()),
                        p -> p.getTalla() == null ? "" : p.getTalla(),
                        p -> p.getColor() == null ? "" : p.getColor()
                ),
                p -> p.getIdProducto() + " " + p.getNombre()
        );
        if (sel != null) {
            productoSeleccionado = sel;
            txtProducto.setText(sel.getIdProducto() + " - " + sel.getNombre());
            txtPrecioUnitario.setText(String.format(Locale.US, "%.2f", sel.getPreUnitario()));
            if (txtCantidad.getText() == null || txtCantidad.getText().isBlank()) {
                txtCantidad.setText("1");
            }
        }
    }

    @FXML
    private void agregarProducto() {
        if (productoSeleccionado == null) {
            mostrarAlerta("Error", "Seleccione un producto con la lupa.");
            return;
        }
        double precioUni;
        int cantidad;
        try {
            precioUni = Double.parseDouble(txtPrecioUnitario.getText().trim());
            if (precioUni <= 0) {
                mostrarAlerta("Error", "El precio unitario debe ser mayor que 0.");
                return;
            }
        } catch (NumberFormatException e) {
            mostrarAlerta("Error", "El precio unitario debe ser un número válido.");
            return;
        }
        try {
            cantidad = Integer.parseInt(txtCantidad.getText().trim());
            if (cantidad <= 0) {
                mostrarAlerta("Error", "La cantidad debe ser mayor que 0.");
                return;
            }
        } catch (NumberFormatException e) {
            mostrarAlerta("Error", "La cantidad debe ser un número entero válido.");
            return;
        }

        double subtotal = precioUni * cantidad;

        VentaDetalle detalle = VentaDetalle.builder()
                .idVentaDetalle(null) // se genera al guardar la venta
                .idProducto(productoSeleccionado)
                .precioUni(precioUni)
                .porceUtil(productoSeleccionado.getPorceUtil())
                .cantidad(cantidad)
                .netoTotal(subtotal)
                .build();

        detalleItems.add(detalle);
        recalcularTotales();

        // Limpiar selección de producto para el siguiente ítem
        productoSeleccionado = null;
        txtProducto.clear();
        txtPrecioUnitario.clear();
        txtCantidad.clear();
    }

    // ============================================================
    //  DIÁLOGO GENÉRICO DE BÚSQUEDA (usado por cliente y producto)
    // ============================================================
    private <T> T buscarEntidad(String titulo, List<T> items, String[] columnas,
                                 List<Function<T, String>> extractores, Function<T, String> filtroTexto) {
        Dialog<T> dialog = new Dialog<>();
        dialog.setTitle(titulo);
        dialog.initModality(Modality.APPLICATION_MODAL);
        dialog.getDialogPane().setStyle("-fx-background-color: #1e2536;");

        TextField txtFiltro = new TextField();
        txtFiltro.setPromptText("Escriba para buscar...");
        txtFiltro.setStyle("-fx-background-color: #111827; -fx-text-fill: white; -fx-prompt-text-fill: #6b7280; " +
                "-fx-border-color: #2d3a52; -fx-border-radius: 6; -fx-background-radius: 6; -fx-padding: 8;");

        TableView<T> tabla = new TableView<>();
        for (int i = 0; i < columnas.length; i++) {
            final int idx = i;
            TableColumn<T, String> col = new TableColumn<>(columnas[i]);
            col.setCellValueFactory(cd -> new SimpleStringProperty(extractores.get(idx).apply(cd.getValue())));
            col.setPrefWidth(idx == 0 ? 90 : 140);
            tabla.getColumns().add(col);
        }
        tabla.setPrefHeight(320);

        ObservableList<T> data = FXCollections.observableArrayList(items);
        tabla.setItems(data);

        txtFiltro.textProperty().addListener((obs, oldV, newV) -> {
            String f = newV == null ? "" : newV.toLowerCase();
            data.setAll(items.stream()
                    .filter(it -> filtroTexto.apply(it).toLowerCase().contains(f))
                    .collect(Collectors.toList()));
        });

        VBox root = new VBox(10, txtFiltro, tabla);
        root.setPadding(new Insets(12));
        root.setPrefWidth(560);
        dialog.getDialogPane().setContent(root);
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
        dialog.getDialogPane().lookupButton(ButtonType.OK).setDisable(true);

        tabla.getSelectionModel().selectedItemProperty().addListener((obs, o, n) ->
                dialog.getDialogPane().lookupButton(ButtonType.OK).setDisable(n == null));

        tabla.setOnMouseClicked(e -> {
            if (e.getClickCount() == 2 && tabla.getSelectionModel().getSelectedItem() != null) {
                dialog.setResult(tabla.getSelectionModel().getSelectedItem());
                dialog.close();
            }
        });

        dialog.setResultConverter(bt -> bt == ButtonType.OK ? tabla.getSelectionModel().getSelectedItem() : null);

        txtFiltro.requestFocus();
        return dialog.showAndWait().orElse(null);
    }

    // ============================================================
    //  GUARDAR / ELIMINAR / LIMPIAR
    // ============================================================
    @FXML
    private void guardar() {
        if (txtIdVenta.getText().isEmpty() || clienteSeleccionado == null || dpFechaVenta.getValue() == null) {
            mostrarAlerta("Error", "ID, Cliente y Fecha son obligatorios.");
            return;
        }
        if (detalleItems.isEmpty()) {
            mostrarAlerta("Error", "Agregue al menos un producto a la venta.");
            return;
        }
        // Validar que el ID no sea negativo
        try {
            int id = Integer.parseInt(txtIdVenta.getText());

            if (id <= 0) {
                mostrarAlerta("Error", "El ID de Venta debe ser un número mayor que 0.");
                return;
            }

        } catch (NumberFormatException e) {
            mostrarAlerta("Error", "El ID de Venta debe ser un número válido.");
            return;
        }
        try {
            // CORRECCIÓN APLICADA: Se usa loginUsuario en lugar de findByUsuarioAndClave
            Usuario usuarioResponsable;
            Optional<Usuario> optUsu = usuarioService.loginUsuario("juan123", "juan123456");

            if(optUsu.isPresent()){
                usuarioResponsable = optUsu.get();
            } else {
                usuarioResponsable = new Usuario();
                usuarioResponsable.setIdUsuario("1");
            }

            Venta v = Venta.builder()
                    .idVenta(txtIdVenta.getText())
                    .dniCliente(clienteSeleccionado)
                    .fechaVenta(dpFechaVenta.getValue())
                    .netoTotal(Double.parseDouble(txtNetoTotal.getText()))
                    .igv(Double.parseDouble(txtIgv.getText()))
                    .precioTotal(Double.parseDouble(txtPrecioTotal.getText()))
                    .idUsuario(usuarioResponsable)
                    .build();

            boolean esEdicion = ventaService.existsById(v.getIdVenta());
            if (esEdicion) {
                ventaService.update(v.getIdVenta(), v);
                // Se borra el detalle anterior para regrabarlo con los ítems actuales
                ventaDetalleRepository.deleteByIdVenta(v.getIdVenta());
            } else {
                ventaService.save(v);
            }

            int contador = 1;
            for (VentaDetalle det : detalleItems) {
                VentaDetalle nuevo = VentaDetalle.builder()
                        .idVentaDetalle(("VD" + v.getIdVenta() + "-" + contador))
                        .idVenta(v)
                        .idProducto(det.getIdProducto())
                        .precioUni(det.getPrecioUni())
                        .porceUtil(det.getPorceUtil())
                        .cantidad(det.getCantidad())
                        .netoTotal(det.getNetoTotal())
                        .build();
                ventaDetalleService.save(nuevo);
                contador++;
            }

            cargarDatos();
            seleccionarVentaPorId(v.getIdVenta());

            // Se vacía el carrito de productos DESPUÉS de guardar, para que la
            // siguiente venta que se registre empiece sin arrastrar productos
            // de esta venta ya guardada (evita que se sumen entre sí).
            detalleItems.clear();
            productoSeleccionado = null;
            txtProducto.clear();
            txtPrecioUnitario.clear();
            txtCantidad.clear();
        } catch (NumberFormatException e) {
            mostrarAlerta("Error", "Los montos deben ser numéricos.");
        }
    }

    /** Selecciona en la tabla la venta con el ID dado (usado tras Guardar, para poder generar la boleta al toque). */
    private void seleccionarVentaPorId(String idVenta) {
        lista.stream()
                .filter(x -> x.getIdVenta().equals(idVenta))
                .findFirst()
                .ifPresent(v -> tblVenta.getSelectionModel().select(v));
    }

    @FXML
    private void eliminar() {
        Venta sel = tblVenta.getSelectionModel().getSelectedItem();
        if (sel == null) {
            mostrarAlerta("Error", "Seleccione una venta.");
            return;
        }
        ventaDetalleRepository.deleteByIdVenta(sel.getIdVenta());
        ventaService.delete(sel.getIdVenta());

        // Al eliminar una venta completa, sí se limpia todo (datos + productos),
        // porque la venta y su detalle ya no existen.
        limpiar();
        productoSeleccionado = null;
        txtProducto.clear();
        txtPrecioUnitario.clear();
        txtCantidad.clear();
        detalleItems.clear();

        cargarDatos();
    }

    @FXML
    private void limpiar() {
        // Solo limpia los campos de "Datos de la Venta".
        // La tabla de "Productos de la Venta" (detalleItems) NO se toca.
        txtIdVenta.clear();
        dpFechaVenta.setValue(LocalDate.now());
        clienteSeleccionado = null;
        txtCliente.clear();
        txtNetoTotal.clear();
        txtIgv.clear();
        txtPrecioTotal.clear();

        tblVenta.getSelectionModel().clearSelection();
    }

    @FXML
    private void generarBoleta() {
        Venta sel = tblVenta.getSelectionModel().getSelectedItem();
        try {
            Comprobante comprobante = (sel != null)
                    ? construirComprobante(sel)
                    : construirComprobanteDesdeFormulario();
            mostrarVistaPrevia(comprobante);
        } catch (IllegalStateException e) {
            mostrarAlerta("Error", e.getMessage());
        } catch (Exception e) {
            mostrarAlerta("Error", "No se pudo generar la boleta: " + e.getMessage());
        }
    }

    /** Construye la boleta a partir de una venta ya guardada (seleccionada en la tabla).
     *  Solo se incluye el ÚLTIMO producto del detalle, no se juntan todos. */
    private Comprobante construirComprobante(Venta v) {
        List<VentaDetalle> detalles = ventaDetalleRepository.findByIdVenta(v.getIdVenta());
        if (detalles.isEmpty()) {
            throw new IllegalStateException("Esta venta no tiene productos registrados.");
        }
        VentaDetalle ultimo = detalles.get(detalles.size() - 1);

        ItemComprobante item = ItemComprobante.builder()
                .cantidad(ultimo.getCantidad())
                .descripcion(ultimo.getIdProducto().getNombre())
                .precioUnitario(ultimo.getPrecioUni())
                .subtotal(ultimo.getNetoTotal())
                .build();

        double neto = ultimo.getNetoTotal();
        double igv = neto * 0.18;

        Cliente cliente = v.getDniCliente();

        return Comprobante.builder()
                .razonSocial("SysVentas Polos E.I.R.L.")
                .rucEmisor("20123456789")
                .direccion("Av. Ejemplo 123")
                .ubigeo("Puno - Puno - Puno")
                .telefono("051-123456")
                .tipoDocumento("BOLETA DE VENTA ELECTRÓNICA")
                .serie("B001")
                .numero(v.getIdVenta())
                .fechaEmision(v.getFechaVenta().format(DateTimeFormatter.ofPattern("dd/MM/yyyy")))
                .moneda("PEN")
                .tipoDocCliente("DNI")
                .nroDocCliente(cliente.getDni())
                .nombreCliente(cliente.getNombre())
                .direccionCliente(cliente.getDireccion())
                .items(List.of(item))
                .opGravadas(neto)
                .igv(igv)
                .total(neto)
                .build();
    }

    /** Construye la boleta directamente con lo que hay en pantalla (formulario + carrito de productos),
     *  para cuando el usuario aún no ha guardado la venta o no la tiene seleccionada en la tabla.
     *  Solo se incluye el ÚLTIMO producto agregado al carrito, no se juntan todos. */
    private Comprobante construirComprobanteDesdeFormulario() {
        if (clienteSeleccionado == null) {
            throw new IllegalStateException("Seleccione un cliente para generar la boleta.");
        }
        if (dpFechaVenta.getValue() == null) {
            throw new IllegalStateException("Seleccione la fecha de venta.");
        }
        if (detalleItems.isEmpty()) {
            throw new IllegalStateException("Agregue al menos un producto para generar la boleta.");
        }

        VentaDetalle ultimo = detalleItems.get(detalleItems.size() - 1);

        ItemComprobante item = ItemComprobante.builder()
                .cantidad(ultimo.getCantidad())
                .descripcion(ultimo.getIdProducto().getNombre())
                .precioUnitario(ultimo.getPrecioUni())
                .subtotal(ultimo.getNetoTotal())
                .build();

        double neto = ultimo.getNetoTotal();
        double igv = neto * 0.18;

        String numero = (txtIdVenta.getText() == null || txtIdVenta.getText().isBlank())
                ? "S/N" : txtIdVenta.getText();

        return Comprobante.builder()
                .razonSocial("SysVentas Polos E.I.R.L.")
                .rucEmisor("20123456789")
                .direccion("Av. Ejemplo 123")
                .ubigeo("Puno - Puno - Puno")
                .telefono("051-123456")
                .tipoDocumento("BOLETA DE VENTA ELECTRÓNICA")
                .serie("B001")
                .numero(numero)
                .fechaEmision(dpFechaVenta.getValue().format(DateTimeFormatter.ofPattern("dd/MM/yyyy")))
                .moneda("PEN")
                .tipoDocCliente("DNI")
                .nroDocCliente(clienteSeleccionado.getDni())
                .nombreCliente(clienteSeleccionado.getNombre())
                .direccionCliente(clienteSeleccionado.getDireccion())
                .items(List.of(item))
                .opGravadas(neto)
                .igv(igv)
                .total(neto)
                .build();
    }

    /** Convierte texto a double sin lanzar excepción; si no es válido, devuelve 0.0 */
    private double parseDoubleSeguro(String texto) {
        try {
            return Double.parseDouble(texto.trim());
        } catch (Exception e) {
            return 0.0;
        }
    }

    private void mostrarVistaPrevia(Comprobante comprobante) {
        ComprobanteView view = new ComprobanteView(comprobante);
        ScrollPane scroll = new ScrollPane(view.construir());
        scroll.setFitToWidth(true);

        Button btnImprimir = new Button("🖨  Imprimir");
        btnImprimir.setStyle("-fx-background-color:#166534; -fx-text-fill:white; -fx-font-weight:bold; " +
                "-fx-padding:8 16 8 16; -fx-background-radius:6; -fx-cursor:hand;");
        btnImprimir.setOnAction(e -> imprimirBoleta(comprobante));

        Button btnExportar = new Button("📄  Exportar PDF");
        btnExportar.setStyle("-fx-background-color:#1a4a8a; -fx-text-fill:white; -fx-font-weight:bold; " +
                "-fx-padding:8 16 8 16; -fx-background-radius:6; -fx-cursor:hand;");
        btnExportar.setOnAction(e -> exportarPdf(comprobante));

        HBox barra = new HBox(10, btnImprimir, btnExportar);
        barra.setPadding(new Insets(10));
        barra.setStyle("-fx-background-color:#1e2536;");
        barra.setAlignment(Pos.CENTER_RIGHT);

        BorderPane root = new BorderPane();
        root.setTop(barra);
        root.setCenter(scroll);

        Stage stage = new Stage();
        stage.setTitle("Vista previa - Boleta " + comprobante.getNumero());
        stage.setScene(new Scene(root, 800, 650));
        stage.show();
    }

    /** Genera el PDF en un archivo temporal y lo envía directo a la impresora predeterminada del sistema. */
    private void imprimirBoleta(Comprobante comprobante) {
        try {
            File temp = File.createTempFile("boleta_" + comprobante.getNumero() + "_", ".pdf");
            temp.deleteOnExit();
            new ComprobantePdfService().exportar(comprobante, temp.toPath());

            if (java.awt.Desktop.isDesktopSupported()
                    && java.awt.Desktop.getDesktop().isSupported(java.awt.Desktop.Action.PRINT)) {
                java.awt.Desktop.getDesktop().print(temp);
                mostrarInfo("Imprimiendo", "Se envió la boleta a la impresora predeterminada.");
            } else {
                // Si el sistema no soporta impresión directa, se abre el PDF para imprimir manualmente (Ctrl+P)
                java.awt.Desktop.getDesktop().open(temp);
            }
        } catch (Exception e) {
            mostrarAlerta("Error", "No se pudo imprimir la boleta: " + e.getMessage());
        }
    }

    private void exportarPdf(Comprobante comprobante) {
        FileChooser chooser = new FileChooser();
        chooser.setInitialFileName("Boleta_" + comprobante.getNumero() + ".pdf");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("PDF", "*.pdf"));
        File file = chooser.showSaveDialog(null);
        if (file == null) return;

        try {
            new ComprobantePdfService().exportar(comprobante, file.toPath());
            mostrarInfo("Éxito", "PDF generado correctamente.");
        } catch (Exception e) {
            mostrarAlerta("Error", "No se pudo exportar el PDF: " + e.getMessage());
        }
    }

    private void mostrarInfo(String titulo, String msg) {
        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        alert.setTitle(titulo);
        alert.setContentText(msg);
        alert.showAndWait();
    }

    private void mostrarAlerta(String titulo, String msg) {
        Alert alert = new Alert(Alert.AlertType.WARNING);
        alert.setTitle(titulo);
        alert.setContentText(msg);
        alert.showAndWait();
    }
}
