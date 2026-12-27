package com.dailymarket.order.document;

import com.dailymarket.order.domain.Order;
import com.dailymarket.order.domain.OrderDocument;
import com.dailymarket.order.dto.OrderDtos.DocumentLink;
import com.dailymarket.order.dto.OrderDtos.OrderView;
import com.dailymarket.order.repository.OrderDocumentRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.function.Function;
import org.springframework.stereotype.Service;

/**
 * Receipts and packing slips: rendered from the current order view on every request (weights, refunds and the
 * e-Invoice change after checkout), stored under a stable key registered in order_documents, returned as a link.
 */
@Service
public class DocumentService {

    private final OrderDocumentRepository documents;
    private final DocumentStorage storage;
    private final PdfDocuments pdf;
    private final DocumentProperties props;
    private final Clock clock;

    public DocumentService(OrderDocumentRepository documents, DocumentStorage storage, PdfDocuments pdf,
                           DocumentProperties props, Clock clock) {
        this.documents = documents;
        this.storage = storage;
        this.pdf = pdf;
        this.props = props;
        this.clock = clock;
    }

    /** Call inside a transaction. */
    public DocumentLink receipt(Order o, OrderView view) {
        return render(o, view, "receipt", "receipts/", pdf::receipt);
    }

    public DocumentLink packingSlip(Order o, OrderView view) {
        return render(o, view, "packing_slip", "slips/", pdf::packingSlip);
    }

    private DocumentLink render(Order o, OrderView view, String type, String prefix, Function<OrderView, byte[]> renderer) {
        OrderDocument d = documents.findByOrderIdAndDocumentType(o.getId(), type).orElseGet(() -> {
            OrderDocument n = new OrderDocument();
            n.setOrderId(o.getId());
            n.setDocumentType(type);
            n.setStorageKey(prefix + o.getOrderNumber().toUpperCase() + ".pdf");
            return documents.save(n);
        });
        storage.put(d.getStorageKey(), renderer.apply(view), "application/pdf");
        Duration ttl = Duration.ofMinutes(props.urlTtlMinutes());
        return new DocumentLink(storage.url(d.getStorageKey(), ttl), OffsetDateTime.now(clock).plus(ttl));
    }
}
