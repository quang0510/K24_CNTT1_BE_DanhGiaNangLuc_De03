package vn.rikkei.cinemabox;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import vn.rikkei.cinemabox.booking.Booking;
import vn.rikkei.cinemabox.booking.BookingRepository;
import vn.rikkei.cinemabox.movie.Movie;
import vn.rikkei.cinemabox.movie.MovieRepository;
import vn.rikkei.cinemabox.showtime.Room;
import vn.rikkei.cinemabox.showtime.RoomRepository;
import vn.rikkei.cinemabox.showtime.Showtime;
import vn.rikkei.cinemabox.showtime.ShowtimeRepository;

@SpringBootTest
@AutoConfigureMockMvc
class BookingApiTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ShowtimeRepository showtimeRepository;

    @Autowired
    private BookingRepository bookingRepository;

    @Autowired
    private MovieRepository movieRepository;

    @Autowired
    private RoomRepository roomRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private Showtime createTestShowtime(long price, int availableSeats) {
        Movie movie = movieRepository.findById(1L).orElseThrow();
        Room room = roomRepository.findById(1L).orElseThrow();
        Showtime s = new Showtime();
        s.setMovie(movie);
        s.setRoom(room);
        s.setStartTime(LocalDateTime.of(2026, 12, 20, 19, 0));
        s.setPrice(price);
        s.setAvailableSeats(availableSeats);
        return showtimeRepository.saveAndFlush(s);
    }

    @Test
    void datVeHopLeKhachStandard_tra201VaTruGhe() throws Exception {
        Showtime st = createTestShowtime(80_000L, 10);

        // Customer id=2 là STANDARD trong data.sql
        String body = """
                {"customerId": 2, "showtimeId": %d, "quantity": 2}
                """.formatted(st.getId());

        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.customerId").value(2))
                .andExpect(jsonPath("$.showtimeId").value(st.getId()))
                .andExpect(jsonPath("$.quantity").value(2))
                .andExpect(jsonPath("$.totalAmount").value(160_000))
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.paymentRef").isNotEmpty())
                .andExpect(jsonPath("$.createdAt").isNotEmpty());

        Showtime updated = showtimeRepository.findById(st.getId()).orElseThrow();
        assertEquals(8, updated.getAvailableSeats());
    }

    @Test
    void datVeHopLeKhachGold_giam20PhanTramLamTronXuong() throws Exception {
        // Giá 100.001đ x 1 vé = 100.001đ; giảm 20% = 80.000,8đ -> làm tròn xuống = 80.000đ
        Showtime st = createTestShowtime(100_001L, 5);

        // Customer id=1 là GOLD trong data.sql
        String body = """
                {"customerId": 1, "showtimeId": %d, "quantity": 1}
                """.formatted(st.getId());

        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.totalAmount").value(80_000))
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.paymentRef").isNotEmpty());

        Showtime updated = showtimeRepository.findById(st.getId()).orElseThrow();
        assertEquals(4, updated.getAvailableSeats());
    }

    @Test
    void duLieuSaiHoacKhongTonTai_tra400Va404() throws Exception {
        Showtime st = createTestShowtime(90_000L, 10);

        // quantity = 0 -> 400 VALIDATION_FAILED
        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"customerId": 2, "showtimeId": %d, "quantity": 0}
                                """.formatted(st.getId())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details[0].field").value("quantity"));

        // quantity = 7 -> 400 VALIDATION_FAILED
        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"customerId": 2, "showtimeId": %d, "quantity": 7}
                                """.formatted(st.getId())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"));

        // customer không tồn tại -> 404 NOT_FOUND
        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"customerId": 99999, "showtimeId": %d, "quantity": 1}
                                """.formatted(st.getId())))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));

        // showtime không tồn tại -> 404 NOT_FOUND
        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"customerId": 2, "showtimeId": 99999, "quantity": 1}
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));

        // Ghế không bị thay đổi
        assertEquals(10, showtimeRepository.findById(st.getId()).orElseThrow().getAvailableSeats());
    }

    @Test
    void khongDuGhe_tra409VaKhongDoiDuLieu() throws Exception {
        Showtime st = createTestShowtime(100_000L, 2);
        long bookingsBefore = bookingRepository.count();

        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"customerId": 2, "showtimeId": %d, "quantity": 3}
                                """.formatted(st.getId())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("NOT_ENOUGH_SEATS"));

        assertEquals(2, showtimeRepository.findById(st.getId()).orElseThrow().getAvailableSeats());
        assertEquals(bookingsBefore, bookingRepository.count());
    }

    @Test
    void thanhToanBiTuChoi_tra402VaHoanTacDuLieu() throws Exception {
        // 250.000 x 5 = 1.250.000 > hạn mức 1.000.000 của FakePaymentGateway
        Showtime st = createTestShowtime(250_000L, 10);
        long bookingsBefore = bookingRepository.count();

        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"customerId": 2, "showtimeId": %d, "quantity": 5}
                                """.formatted(st.getId())))
                .andExpect(status().isPaymentRequired())
                .andExpect(jsonPath("$.status").value(402))
                .andExpect(jsonPath("$.error").value("PAYMENT_FAILED"));

        // Số ghế giữ nguyên như ban đầu và không còn bản ghi booking nào được lưu
        assertEquals(10, showtimeRepository.findById(st.getId()).orElseThrow().getAvailableSeats());
        assertEquals(bookingsBefore, bookingRepository.count());
    }

    @Test
    void huyVeConfirmed_tra200VaTraLaiGhe_huyLanHaiTra409() throws Exception {
        Showtime st = createTestShowtime(100_000L, 10);

        MvcResult createResult = mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"customerId": 2, "showtimeId": %d, "quantity": 3}
                                """.formatted(st.getId())))
                .andExpect(status().isCreated())
                .andReturn();

        JsonNode created = objectMapper.readTree(createResult.getResponse().getContentAsString());
        long bookingId = created.get("id").asLong();
        assertEquals(7, showtimeRepository.findById(st.getId()).orElseThrow().getAvailableSeats());

        // Huỷ lần 1 -> 200, status CANCELLED, ghế trả về 10
        mvc.perform(post("/api/bookings/" + bookingId + "/cancel"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(bookingId))
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        assertEquals(10, showtimeRepository.findById(st.getId()).orElseThrow().getAvailableSeats());

        // Huỷ lần 2 -> 409 INVALID_STATE
        mvc.perform(post("/api/bookings/" + bookingId + "/cancel"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("INVALID_STATE"));

        // Huỷ vé không tồn tại -> 404 NOT_FOUND
        mvc.perform(post("/api/bookings/999999/cancel"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));
    }

    @Test
    void rangBuocCoSoDuLieu_chanSoGheAm() {
        Showtime st = createTestShowtime(100_000L, 5);

        assertThrows(DataIntegrityViolationException.class, () ->
                jdbcTemplate.update("UPDATE showtimes SET available_seats = -1 WHERE id = ?", st.getId()));
    }

    @Test
    void datVeDongThoiNhieuLuong_khongBanVuotGhe() throws Exception {
        int initialSeats = 8;
        int threads = 20;
        Showtime st = createTestShowtime(100_000L, initialSeats);

        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> futures = new ArrayList<>();

        String payload = """
                {"customerId": 2, "showtimeId": %d, "quantity": 2}
                """.formatted(st.getId());

        for (int i = 0; i < threads; i++) {
            futures.add(pool.submit(() -> {
                ready.countDown();
                start.await();
                return mvc.perform(post("/api/bookings")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(payload))
                        .andReturn()
                        .getResponse()
                        .getStatus();
            }));
        }

        ready.await();
        start.countDown();

        int successCount = 0;
        int conflictCount = 0;
        for (Future<Integer> f : futures) {
            int status = f.get();
            if (status == 201) {
                successCount++;
            } else if (status == 409) {
                conflictCount++;
            } else {
                throw new AssertionError("Mã trạng thái không mong đợi: " + status);
            }
        }
        pool.shutdown();

        assertEquals(4, successCount, "8 ghế, mỗi request 2 vé -> phải có đúng 4 request thành công");
        assertEquals(threads - 4, conflictCount, "Các request còn lại phải bị từ chối 409 NOT_ENOUGH_SEATS");

        int remainingSeats = showtimeRepository.findById(st.getId()).orElseThrow().getAvailableSeats();
        assertEquals(0, remainingSeats);

        List<Booking> confirmedBookings = bookingRepository.findAll().stream()
                .filter(b -> b.getShowtime().getId().equals(st.getId()) && "CONFIRMED".equals(b.getStatus()))
                .toList();
        int soldSeats = confirmedBookings.stream().mapToInt(Booking::getQuantity).sum();
        assertEquals(initialSeats, remainingSeats + soldSeats);
        for (Booking b : confirmedBookings) {
            assertNotNull(b.getPaymentRef());
            assertFalse(b.getPaymentRef().isBlank());
        }
    }

    @Test
    void datVeDongThoiLanThanhToanLoi_maTraVeVaDuLieuDung() throws Exception {
        // Suất chiếu 10 ghế, giá 250.000đ:
        // - 8 request đặt 2 vé (500.000đ -> hợp lệ, tối đa 5 request thành công)
        // - 4 request đặt 5 vé (1.250.000đ -> bị từ chối thanh toán 402 hoặc 409 nếu hết ghế)
        int initialSeats = 10;
        int validRequests = 8;
        int failPaymentRequests = 4;
        int totalThreads = validRequests + failPaymentRequests;
        Showtime st = createTestShowtime(250_000L, initialSeats);

        ExecutorService pool = Executors.newFixedThreadPool(totalThreads);
        CountDownLatch ready = new CountDownLatch(totalThreads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> validFutures = new ArrayList<>();
        List<Future<Integer>> failFutures = new ArrayList<>();

        String validPayload = """
                {"customerId": 2, "showtimeId": %d, "quantity": 2}
                """.formatted(st.getId());
        String failPayload = """
                {"customerId": 2, "showtimeId": %d, "quantity": 5}
                """.formatted(st.getId());

        for (int i = 0; i < failPaymentRequests; i++) {
            failFutures.add(pool.submit(() -> {
                ready.countDown();
                start.await();
                return mvc.perform(post("/api/bookings")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(failPayload))
                        .andReturn()
                        .getResponse()
                        .getStatus();
            }));
        }
        for (int i = 0; i < validRequests; i++) {
            validFutures.add(pool.submit(() -> {
                ready.countDown();
                start.await();
                return mvc.perform(post("/api/bookings")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(validPayload))
                        .andReturn()
                        .getResponse()
                        .getStatus();
            }));
        }

        ready.await();
        start.countDown();

        int valid201 = 0;
        int valid409 = 0;
        for (Future<Integer> f : validFutures) {
            int code = f.get();
            if (code == 201) {
                valid201++;
            } else if (code == 409) {
                valid409++;
            } else {
                throw new AssertionError("Request hợp lệ trả mã bất thường: " + code);
            }
        }

        int fail402Or409 = 0;
        for (Future<Integer> f : failFutures) {
            int code = f.get();
            assertTrue(code == 402 || code == 409, "Request thanh toán lỗi phải trả 402 hoặc 409, nhận: " + code);
            fail402Or409++;
        }
        pool.shutdown();

        assertEquals(5, valid201, "Phải bán đúng 10 ghế (5 request x 2 vé) bất chấp các request lỗi thanh toán xen kẽ");
        assertEquals(validRequests - 5, valid409);
        assertEquals(failPaymentRequests, fail402Or409);

        int remainingSeats = showtimeRepository.findById(st.getId()).orElseThrow().getAvailableSeats();
        assertEquals(0, remainingSeats);

        List<Booking> confirmedBookings = bookingRepository.findAll().stream()
                .filter(b -> b.getShowtime().getId().equals(st.getId()) && "CONFIRMED".equals(b.getStatus()))
                .toList();
        int soldSeats = confirmedBookings.stream().mapToInt(Booking::getQuantity).sum();
        assertEquals(initialSeats, remainingSeats + soldSeats);
        for (Booking b : confirmedBookings) {
            assertNotNull(b.getPaymentRef());
            assertFalse(b.getPaymentRef().isBlank());
        }
    }
}
