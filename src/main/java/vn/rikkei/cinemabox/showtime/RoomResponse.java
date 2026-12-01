package vn.rikkei.cinemabox.showtime;

public record RoomResponse(
        Long id,
        String name,
        Integer totalSeats,
        long showtimeCount) {
}
