-- I2. Suất chiếu buổi tối còn ghế (xem đề). Viết MỘT câu SELECT bên dưới, kết thúc bằng dấu ;
SELECT m.title, r.name AS room_name, s.start_time, s.available_seats
FROM showtimes s
JOIN movies m ON m.id = s.movie_id
JOIN rooms r ON r.id = s.room_id
WHERE HOUR(s.start_time) >= 18
  AND s.available_seats >= 1
ORDER BY s.start_time ASC, room_name ASC;
